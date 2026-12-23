package com.wego.domain.expense;

import com.wego.entity.SplitType;
import com.wego.exception.ValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Works out what each person owes of an expense, for every way of sharing one.
 *
 * The only place that knows how an expense is divided, what is checked before it is, and
 * where the cent that rounding leaves over goes.
 *
 * @contract
 *   - invariant: the shares of an expense add up to its amount, to the cent
 *   - invariant: what rounding leaves over goes to the first person whose share is above
 *                zero; someone who owes nothing is never given a cent
 *   - invariant: the shares come back in the order the parts were given
 */
public final class SplitCalculator {

    private static final int SCALE = 2;
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    /** How far percentages may be from 100 in all: three people at 33.33 are 99.99. */
    private static final BigDecimal PERCENT_TOLERANCE = new BigDecimal("0.01");

    private SplitCalculator() {
    }

    /**
     * One person's part of an expense, as it was asked for. Which of the three values
     * counts depends on the way of sharing; equally needs none.
     */
    public record Part(UUID personId, BigDecimal amount, BigDecimal percentage, Integer shares) {

        public static Part of(UUID personId) {
            return new Part(personId, null, null, null);
        }

        public static Part amount(UUID personId, BigDecimal amount) {
            return new Part(personId, amount, null, null);
        }

        public static Part percentage(UUID personId, BigDecimal percentage) {
            return new Part(personId, null, percentage, null);
        }

        public static Part shares(UUID personId, Integer shares) {
            return new Part(personId, null, null, shares);
        }
    }

    /** What one person owes of the expense. */
    public record Share(UUID personId, BigDecimal amount) {
    }

    /**
     * @contract
     *   - pre: type != null, total != null, parts != null
     *   - post: one share per part, in the same order, adding up to total
     *   - throws: ValidationException SPLITS_REQUIRED when there is nobody to share with;
     *             SPLIT_AMOUNT_MISMATCH when amounts do not add up to total exactly or one
     *             is below zero;
     *             PERCENTAGE_SUM_INVALID when percentages do not add up to 100 or one is
     *             below zero;
     *             SHARES_INVALID when a number of shares is negative or all are zero
     */
    public static List<Share> split(SplitType type, BigDecimal total, List<Part> parts) {
        if (parts.isEmpty()) {
            throw new ValidationException("SPLITS_REQUIRED", "至少要有一個人分攤這筆花費。");
        }
        return switch (type) {
            case EQUAL -> inProportion(total, parts, part -> BigDecimal.ONE);
            case CUSTOM -> byAmount(total, parts);
            case PERCENTAGE -> byPercentage(total, parts);
            case SHARES -> byShares(total, parts);
        };
    }

    /**
     * The shares of an expense whose amount changed, when nobody said how to share the
     * new amount: each person keeps the proportion they had.
     *
     * @contract
     *   - pre: newTotal != null, current is not empty
     *   - post: the same people in the same order, adding up to newTotal
     *   - post: shares that were all zero are shared equally
     */
    public static List<Share> rescale(BigDecimal newTotal, List<Share> current) {
        List<Part> parts = current.stream().map(share -> Part.amount(share.personId(), share.amount())).toList();
        boolean nothing = parts.stream().allMatch(part -> amountOf(part).signum() == 0);
        return inProportion(newTotal, parts, nothing ? part -> BigDecimal.ONE : SplitCalculator::amountOf);
    }

    /**
     * Whether these amounts can be the shares of an expense of `total`. A form asks this
     * to say what is wrong next to the field; split() refuses the same shares.
     *
     * @contract
     *   - pre: total != null, amounts != null and without nulls
     *   - post: true when none is below zero and they add up to exactly total
     */
    public static boolean addUpTo(BigDecimal total, Collection<BigDecimal> amounts) {
        BigDecimal sum = amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return amounts.stream().noneMatch(amount -> amount.signum() < 0) && sum.compareTo(total) == 0;
    }

    /**
     * Whether these percentages can be the shares of an expense.
     *
     * @contract
     *   - pre: percentages != null and without nulls
     *   - post: true when none is below zero and they add up to 100, give or take 0.01
     *           (three people at 33.33 each)
     */
    public static boolean makeUpTheWhole(Collection<BigDecimal> percentages) {
        BigDecimal sum = percentages.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return percentages.stream().noneMatch(percentage -> percentage.signum() < 0)
                && sum.subtract(HUNDRED).abs().compareTo(PERCENT_TOLERANCE) <= 0;
    }

    private static List<Share> byAmount(BigDecimal total, List<Part> parts) {
        List<BigDecimal> amounts = parts.stream().map(SplitCalculator::amountOf).toList();
        BigDecimal sum = amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (!addUpTo(total, amounts)) {
            throw new ValidationException("SPLIT_AMOUNT_MISMATCH",
                    String.format("每個人的金額加起來（%s）要等於這筆花費的金額（%s）。",
                            sum.setScale(SCALE, RoundingMode.HALF_UP), total.setScale(SCALE, RoundingMode.HALF_UP)));
        }
        return parts.stream().map(part -> new Share(part.personId(), amountOf(part))).toList();
    }

    private static List<Share> byPercentage(BigDecimal total, List<Part> parts) {
        List<BigDecimal> percentages = parts.stream().map(SplitCalculator::percentageOf).toList();
        BigDecimal sum = percentages.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (!makeUpTheWhole(percentages)) {
            throw new ValidationException("PERCENTAGE_SUM_INVALID",
                    String.format("百分比加起來要是 100%%，現在是 %s%%。", sum.setScale(SCALE, RoundingMode.HALF_UP)));
        }
        return inProportion(total, parts, SplitCalculator::percentageOf);
    }

    private static List<Share> byShares(BigDecimal total, List<Part> parts) {
        boolean negative = parts.stream().anyMatch(part -> sharesOf(part).signum() < 0);
        boolean nothing = parts.stream().allMatch(part -> sharesOf(part).signum() == 0);
        if (negative || nothing) {
            throw new ValidationException("SHARES_INVALID", "份數要是 0 以上的整數，而且至少有一個人不是 0。");
        }
        return inProportion(total, parts, SplitCalculator::sharesOf);
    }

    /**
     * Divides total by each part's weight, rounds to the cent, and gives what is left
     * over (it may be below zero) to the first part that has any weight.
     */
    private static List<Share> inProportion(BigDecimal total, List<Part> parts, Function<Part, BigDecimal> weightOf) {
        BigDecimal weights = parts.stream().map(weightOf).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BigDecimal> amounts = new ArrayList<>();
        BigDecimal given = BigDecimal.ZERO;
        int takesLeftover = -1;
        for (int i = 0; i < parts.size(); i++) {
            BigDecimal weight = weightOf.apply(parts.get(i));
            BigDecimal amount = total.multiply(weight).divide(weights, SCALE, RoundingMode.HALF_UP);
            amounts.add(amount);
            given = given.add(amount);
            if (takesLeftover < 0 && weight.signum() > 0) {
                takesLeftover = i;
            }
        }
        if (takesLeftover >= 0) {
            amounts.set(takesLeftover, amounts.get(takesLeftover).add(total.subtract(given)));
        }

        List<Share> shares = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            shares.add(new Share(parts.get(i).personId(), amounts.get(i)));
        }
        return shares;
    }

    private static BigDecimal amountOf(Part part) {
        return part.amount() != null ? part.amount() : BigDecimal.ZERO;
    }

    private static BigDecimal percentageOf(Part part) {
        return part.percentage() != null ? part.percentage() : BigDecimal.ZERO;
    }

    /** A part that names no number of shares counts as one share. */
    private static BigDecimal sharesOf(Part part) {
        return BigDecimal.valueOf(part.shares() != null ? part.shares() : 1);
    }
}
