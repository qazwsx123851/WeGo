package com.wego.domain.expense;

import com.wego.domain.expense.SplitCalculator.Part;
import com.wego.domain.expense.SplitCalculator.Share;
import com.wego.entity.SplitType;
import com.wego.exception.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("SplitCalculator")
class SplitCalculatorTest {

    private final UUID ming = UUID.randomUUID();
    private final UUID mika = UUID.randomUUID();
    private final UUID ken = UUID.randomUUID();

    private static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }

    private static List<String> amounts(List<Share> shares) {
        return shares.stream().map(share -> share.amount().toPlainString()).toList();
    }

    private static BigDecimal sum(List<Share> shares) {
        return shares.stream().map(Share::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Nested
    @DisplayName("every way of sharing adds up to the expense")
    class AddsUp {

        @ParameterizedTest(name = "{0} among {1}")
        @CsvSource({"100, 3", "200, 3", "0.01, 3", "1000, 7", "99.99, 2", "100, 1"})
        @DisplayName("equally")
        void equally(String total, int people) {
            List<Part> parts = IntStream.range(0, people).mapToObj(i -> Part.of(UUID.randomUUID())).toList();

            List<Share> shares = SplitCalculator.split(SplitType.EQUAL, money(total), parts);

            assertThat(shares).hasSize(people);
            assertThat(sum(shares)).isEqualByComparingTo(total);
        }

        @Test
        @DisplayName("by shares: 100 in three equal shares is 33.34, 33.33, 33.33 - not 99.99")
        void byShares() {
            List<Share> shares = SplitCalculator.split(SplitType.SHARES, money("100"),
                    List.of(Part.shares(ming, 1), Part.shares(mika, 1), Part.shares(ken, 1)));

            assertThat(amounts(shares)).containsExactly("33.34", "33.33", "33.33");
        }

        @Test
        @DisplayName("by shares: 200 in three equal shares is 66.66, 66.67, 66.67 - not 200.01")
        void bySharesRoundedUp() {
            List<Share> shares = SplitCalculator.split(SplitType.SHARES, money("200"),
                    List.of(Part.shares(ming, 1), Part.shares(mika, 1), Part.shares(ken, 1)));

            assertThat(amounts(shares)).containsExactly("66.66", "66.67", "66.67");
        }

        @Test
        @DisplayName("by percentage: 100.01 at 33.33 / 33.33 / 33.34 adds up to 100.01")
        void byPercentage() {
            List<Share> shares = SplitCalculator.split(SplitType.PERCENTAGE, money("100.01"),
                    List.of(Part.percentage(ming, money("33.33")), Part.percentage(mika, money("33.33")),
                            Part.percentage(ken, money("33.34"))));

            assertThat(sum(shares)).isEqualByComparingTo("100.01");
        }

        @Test
        @DisplayName("what rounding leaves over goes to the first person who shares at all, never to someone at zero")
        void leftoverSkipsZero() {
            List<Share> shares = SplitCalculator.split(SplitType.SHARES, money("100"),
                    List.of(Part.shares(ming, 0), Part.shares(mika, 1), Part.shares(ken, 1),
                            Part.shares(UUID.randomUUID(), 1)));

            assertThat(amounts(shares)).containsExactly("0.00", "33.34", "33.33", "33.33");
        }
    }

    @Nested
    @DisplayName("each way of sharing")
    class EachWay {

        @Test
        @DisplayName("equally: 100 among three is 33.34, 33.33, 33.33, in the order given")
        void equally() {
            List<Share> shares = SplitCalculator.split(SplitType.EQUAL, money("100"),
                    List.of(Part.of(ming), Part.of(mika), Part.of(ken)));

            assertThat(shares).extracting(Share::personId).containsExactly(ming, mika, ken);
            assertThat(amounts(shares)).containsExactly("33.34", "33.33", "33.33");
        }

        @Test
        @DisplayName("by amount: the amounts as given")
        void byAmount() {
            List<Share> shares = SplitCalculator.split(SplitType.CUSTOM, money("100"),
                    List.of(Part.amount(ming, money("70")), Part.amount(mika, money("30"))));

            assertThat(shares).containsExactly(new Share(ming, money("70")), new Share(mika, money("30")));
        }

        @Test
        @DisplayName("by percentage: 1000 at 50 / 30 / 20")
        void byPercentage() {
            List<Share> shares = SplitCalculator.split(SplitType.PERCENTAGE, money("1000"),
                    List.of(Part.percentage(ming, money("50")), Part.percentage(mika, money("30")),
                            Part.percentage(ken, money("20"))));

            assertThat(amounts(shares)).containsExactly("500.00", "300.00", "200.00");
        }

        @Test
        @DisplayName("by shares: 400 at 2 : 1 : 1; a part that names no number counts as one share")
        void byShares() {
            List<Share> shares = SplitCalculator.split(SplitType.SHARES, money("400"),
                    List.of(Part.shares(ming, 2), Part.shares(mika, 1), Part.of(ken)));

            assertThat(amounts(shares)).containsExactly("200.00", "100.00", "100.00");
        }
    }

    @Nested
    @DisplayName("an expense whose amount changed")
    class Rescaled {

        @Test
        @DisplayName("the shares keep their proportions and add up to the new amount")
        void keepsProportions() {
            List<Share> shares = SplitCalculator.rescale(money("200"),
                    List.of(new Share(ming, money("70")), new Share(mika, money("30"))));

            assertThat(shares).extracting(Share::personId).containsExactly(ming, mika);
            assertThat(amounts(shares)).containsExactly("140.00", "60.00");
        }

        @Test
        @DisplayName("rounding still leaves nothing over")
        void addsUp() {
            List<Share> shares = SplitCalculator.rescale(money("100"),
                    List.of(new Share(ming, money("1")), new Share(mika, money("1")), new Share(ken, money("1"))));

            assertThat(amounts(shares)).containsExactly("33.34", "33.33", "33.33");
        }

        @Test
        @DisplayName("shares that were all zero are shared equally")
        void fromNothing() {
            List<Share> shares = SplitCalculator.rescale(money("100"),
                    List.of(new Share(ming, money("0")), new Share(mika, money("0"))));

            assertThat(amounts(shares)).containsExactly("50.00", "50.00");
        }
    }

    @Nested
    @DisplayName("what is refused")
    class Refused {

        @Test
        @DisplayName("nobody to share with, whatever the way")
        void nobody() {
            for (SplitType type : SplitType.values()) {
                assertThatThrownBy(() -> SplitCalculator.split(type, money("100"), List.of()))
                        .as(type.name())
                        .isInstanceOfSatisfying(ValidationException.class,
                                e -> assertThat(e.getErrorCode()).isEqualTo("SPLITS_REQUIRED"));
            }
        }

        @Test
        @DisplayName("amounts that do not add up to the expense, even by one cent")
        void amountsOff() {
            assertThatThrownBy(() -> SplitCalculator.split(SplitType.CUSTOM, money("100"),
                    List.of(Part.amount(ming, money("70")), Part.amount(mika, money("29.99")))))
                    .isInstanceOfSatisfying(ValidationException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo("SPLIT_AMOUNT_MISMATCH"));
        }

        @Test
        @DisplayName("amounts that add up but are written with another scale are the same amount")
        void amountsSameValueOtherScale() {
            List<Share> shares = SplitCalculator.split(SplitType.CUSTOM, money("100.00"),
                    List.of(Part.amount(ming, money("70")), Part.amount(mika, money("30.0"))));

            assertThat(sum(shares)).isEqualByComparingTo("100");
        }

        @Test
        @DisplayName("percentages that do not add up to 100")
        void percentagesOff() {
            assertThatThrownBy(() -> SplitCalculator.split(SplitType.PERCENTAGE, money("100"),
                    List.of(Part.percentage(ming, money("50")), Part.percentage(mika, money("40")))))
                    .isInstanceOfSatisfying(ValidationException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo("PERCENTAGE_SUM_INVALID"));
        }

        @Test
        @DisplayName("a negative amount or percentage, even when the sum comes out right")
        void negative() {
            assertThatThrownBy(() -> SplitCalculator.split(SplitType.CUSTOM, money("100"),
                    List.of(Part.amount(ming, money("150")), Part.amount(mika, money("-50")))))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> SplitCalculator.split(SplitType.PERCENTAGE, money("100"),
                    List.of(Part.percentage(ming, money("150")), Part.percentage(mika, money("-50")))))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("shares that are all zero, or a negative share")
        void sharesOff() {
            assertThatThrownBy(() -> SplitCalculator.split(SplitType.SHARES, money("100"),
                    List.of(Part.shares(ming, 0), Part.shares(mika, 0))))
                    .isInstanceOfSatisfying(ValidationException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo("SHARES_INVALID"));
            assertThatThrownBy(() -> SplitCalculator.split(SplitType.SHARES, money("100"),
                    List.of(Part.shares(ming, -1), Part.shares(mika, 2))))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("the rule a form can ask before anything is saved")
    class Rules {

        @Test
        @DisplayName("amounts: none below zero, adding up to exactly the expense")
        void addUpTo() {
            BigDecimal total = new BigDecimal("100.00");

            assertThat(SplitCalculator.addUpTo(total, List.of(new BigDecimal("60"), new BigDecimal("40")))).isTrue();
            assertThat(SplitCalculator.addUpTo(total, List.of(new BigDecimal("60"), new BigDecimal("39.99")))).isFalse();
            assertThat(SplitCalculator.addUpTo(total, List.of(new BigDecimal("120"), new BigDecimal("-20")))).isFalse();
            assertThat(SplitCalculator.addUpTo(total, List.of())).isFalse();
        }

        @Test
        @DisplayName("percentages: none below zero, adding up to 100 give or take a hundredth")
        void makeUpTheWhole() {
            BigDecimal third = new BigDecimal("33.33");

            assertThat(SplitCalculator.makeUpTheWhole(List.of(third, third, third))).isTrue();
            assertThat(SplitCalculator.makeUpTheWhole(List.of(new BigDecimal("50"), new BigDecimal("50.01")))).isTrue();
            assertThat(SplitCalculator.makeUpTheWhole(List.of(new BigDecimal("50"), new BigDecimal("49.98")))).isFalse();
            assertThat(SplitCalculator.makeUpTheWhole(List.of(new BigDecimal("150"), new BigDecimal("-50")))).isFalse();
        }
    }
}
