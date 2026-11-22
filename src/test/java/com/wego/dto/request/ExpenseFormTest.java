package com.wego.dto.request;

import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.ExpenseSplitResponse;
import com.wego.entity.SplitType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for ExpenseForm.
 *
 * @contract
 *   - What is wrong with the way an expense is shared, in words that say what to change
 *   - The requests the form turns into: what a new expense carries, and what an edit sends
 *     (the shares only when they changed, so paid-back shares are not forgotten)
 *   - The form holding an existing expense
 */
@DisplayName("ExpenseForm")
class ExpenseFormTest {

    private UUID ming;
    private UUID mika;
    private UUID daiki;
    private Set<UUID> people;

    @BeforeEach
    void setUp() {
        ming = UUID.randomUUID();
        mika = UUID.randomUUID();
        daiki = UUID.randomUUID();
        people = Set.of(ming, mika, daiki);
    }

    private ExpenseForm form(String amount) {
        ExpenseForm form = ExpenseForm.blank("JPY", LocalDate.of(2026, 4, 10), ming, List.of(ming, mika, daiki));
        form.setAmount(amount != null ? new BigDecimal(amount) : null);
        return form;
    }

    private ExpenseSplitResponse share(UUID person, String amount) {
        return ExpenseSplitResponse.builder().userId(person).amount(new BigDecimal(amount)).build();
    }

    private ExpenseResponse existing(SplitType type, String amount, ExpenseSplitResponse... shares) {
        return ExpenseResponse.builder()
                .id(UUID.randomUUID())
                .description("一蘭拉麵")
                .amount(new BigDecimal(amount))
                .currency("JPY")
                .paidBy(ming)
                .splitType(type)
                .splits(List.of(shares))
                .category("FOOD")
                .expenseDate(LocalDate.of(2026, 4, 10))
                .note("含服務費")
                .build();
    }

    @Nested
    @DisplayName("blank")
    class Blank {

        @Test
        @DisplayName("the person filling it in paid, everyone shares equally, the category is 其他")
        void blank_defaults() {
            ExpenseForm form = ExpenseForm.blank("JPY", LocalDate.of(2026, 4, 10), mika, List.of(ming, mika, daiki));

            assertThat(form.getAmount()).isNull();
            assertThat(form.getCurrency()).isEqualTo("JPY");
            assertThat(form.getPayerId()).isEqualTo(mika);
            assertThat(form.getParticipantIds()).containsExactly(ming, mika, daiki);
            assertThat(form.splitType()).isEqualTo(SplitType.EQUAL);
            assertThat(form.getCategory()).isEqualTo("OTHER");
            assertThat(form.splitProblem(people)).isNull();
        }
    }

    @Nested
    @DisplayName("splitType and categoryOf")
    class Reading {

        @Test
        @DisplayName("the way of sharing is read whatever its case; anything else is equally")
        void splitType_reading() {
            ExpenseForm form = form("100");
            form.setSplitMethod("percentage");
            assertThat(form.splitType()).isEqualTo(SplitType.PERCENTAGE);
            form.setSplitMethod("CUSTOM");
            assertThat(form.splitType()).isEqualTo(SplitType.CUSTOM);
            form.setSplitMethod("SHARES");
            assertThat(form.splitType()).isEqualTo(SplitType.EQUAL);
            form.setSplitMethod(null);
            assertThat(form.splitType()).isEqualTo(SplitType.EQUAL);
        }

        @Test
        @DisplayName("a category the form does not offer is 其他")
        void categoryOf_reading() {
            assertThat(ExpenseForm.categoryOf("food")).isEqualTo("FOOD");
            assertThat(ExpenseForm.categoryOf(" Transport ")).isEqualTo("TRANSPORT");
            assertThat(ExpenseForm.categoryOf("GAMBLING")).isEqualTo("OTHER");
            assertThat(ExpenseForm.categoryOf(null)).isEqualTo("OTHER");
        }
    }

    @Nested
    @DisplayName("splitProblem")
    class SplitProblem {

        @Test
        @DisplayName("equally: nobody ticked, and someone who is not on the trip")
        void equal() {
            ExpenseForm form = form("4500");
            form.setParticipantIds(new ArrayList<>());
            assertThat(form.splitProblem(people)).isEqualTo("至少選一個人來分攤。");

            form.setParticipantIds(null);
            assertThat(form.splitProblem(people)).isEqualTo("至少選一個人來分攤。");

            form.setParticipantIds(List.of(ming, UUID.randomUUID()));
            assertThat(form.splitProblem(people)).isEqualTo("分攤的人裡有人已經不在行程裡，請重新選。");

            form.setParticipantIds(List.of(mika));
            assertThat(form.splitProblem(people)).isNull();
        }

        @Test
        @DisplayName("by percentage: must add up to 100, and says what it adds up to now")
        void percentage() {
            ExpenseForm form = form("4500");
            form.setSplitMethod("PERCENTAGE");
            assertThat(form.splitProblem(people)).isEqualTo("填每個人要分攤的百分比，加起來要是 100%。");

            form.getPercentages().put(ming.toString(), "50");
            form.getPercentages().put(mika.toString(), "30");
            assertThat(form.splitProblem(people)).isEqualTo("百分比加起來要是 100%，現在是 80%。");

            form.getPercentages().put(daiki.toString(), "20");
            assertThat(form.splitProblem(people)).isNull();

            // thirds do not add up to 100 exactly; a hundredth off is close enough
            form.getPercentages().put(ming.toString(), "33.33");
            form.getPercentages().put(mika.toString(), "33.33");
            form.getPercentages().put(daiki.toString(), "33.33");
            assertThat(form.splitProblem(people)).isNull();
            form.getPercentages().put(daiki.toString(), "33.3");
            assertThat(form.splitProblem(people)).isEqualTo("百分比加起來要是 100%，現在是 99.96%。");
        }

        @Test
        @DisplayName("by percentage: an empty field and a zero are simply people who do not share")
        void percentage_emptyAndZero() {
            ExpenseForm form = form("4500");
            form.setSplitMethod("PERCENTAGE");
            form.getPercentages().put(ming.toString(), "100");
            form.getPercentages().put(mika.toString(), " ");
            form.getPercentages().put(daiki.toString(), "0");

            assertThat(form.splitProblem(people)).isNull();
            assertThat(form.splitRequests()).extracting(CreateExpenseRequest.SplitRequest::getUserId).containsExactly(ming);
        }

        @Test
        @DisplayName("a value that is not a number, or below zero, says what to type")
        void notANumber() {
            ExpenseForm form = form("4500");
            form.setSplitMethod("PERCENTAGE");
            form.getPercentages().put(ming.toString(), "一半");
            assertThat(form.splitProblem(people)).isEqualTo("百分比請填 0 到 100 的數字。");
            form.getPercentages().put(ming.toString(), "-10");
            assertThat(form.splitProblem(people)).isEqualTo("百分比請填 0 到 100 的數字。");

            form.setSplitMethod("CUSTOM");
            form.getCustomAmounts().put(ming.toString(), "1500元");
            assertThat(form.splitProblem(people)).isEqualTo("每個人的金額請填數字，例如 1500。");

            // a key that is not a person's id is a tampered form, answered the same way
            form.getCustomAmounts().clear();
            form.getCustomAmounts().put("someone", "1500");
            assertThat(form.splitProblem(people)).isEqualTo("每個人的金額請填數字，例如 1500。");
        }

        @Test
        @DisplayName("by amount: must add up to the expense, and says both figures in its currency")
        void custom() {
            ExpenseForm form = form("4500");
            form.setSplitMethod("CUSTOM");
            assertThat(form.splitProblem(people)).isEqualTo("填每個人要分攤的金額，加起來要等於總金額。");

            form.getCustomAmounts().put(ming.toString(), "3,000");
            form.getCustomAmounts().put(mika.toString(), "1000");
            assertThat(form.splitProblem(people)).isEqualTo("每個人的金額加起來要等於 ¥4,500，現在是 ¥4,000。");

            form.getCustomAmounts().put(daiki.toString(), "500.00");
            assertThat(form.splitProblem(people)).isNull();
        }

        @Test
        @DisplayName("by amount: while the amount itself is missing the sum is not checked (one message at a time)")
        void custom_withoutAmount() {
            ExpenseForm form = form(null);
            form.setSplitMethod("CUSTOM");
            form.getCustomAmounts().put(ming.toString(), "3000");

            assertThat(form.splitProblem(people)).isNull();
        }

        @Test
        @DisplayName("a share for someone who is not on the trip")
        void outsider() {
            ExpenseForm form = form("4500");
            form.setSplitMethod("CUSTOM");
            form.getCustomAmounts().put(UUID.randomUUID().toString(), "4500");

            assertThat(form.splitProblem(people)).isEqualTo("分攤的人裡有人已經不在行程裡，請重新選。");
        }
    }

    @Nested
    @DisplayName("toCreateRequest")
    class Create {

        @Test
        @DisplayName("an expense without a name is called after its category; everyone ticked shares, each once")
        void create_minimal() {
            ExpenseForm form = form("4500");
            form.setDescription("   ");
            form.setCategory("food");
            form.setParticipantIds(List.of(ming, mika, ming));
            form.setNotes(" ");

            CreateExpenseRequest request = form.toCreateRequest("餐飲", "TWD");

            assertThat(request.getDescription()).isEqualTo("餐飲");
            assertThat(request.getAmount()).isEqualByComparingTo("4500");
            assertThat(request.getCurrency()).isEqualTo("JPY");
            assertThat(request.getPaidBy()).isEqualTo(ming);
            assertThat(request.getSplitType()).isEqualTo(SplitType.EQUAL);
            assertThat(request.getSplits()).extracting(CreateExpenseRequest.SplitRequest::getUserId).containsExactly(ming, mika);
            assertThat(request.getCategory()).isEqualTo("FOOD");
            assertThat(request.getExpenseDate()).isEqualTo(LocalDate.of(2026, 4, 10));
            assertThat(request.getNote()).isNull();
            assertThat(request.getActivityId()).isNull();
        }

        @Test
        @DisplayName("what was typed is kept, trimmed; a form without a currency takes the trip's")
        void create_full() {
            ExpenseForm form = form("120.5");
            form.setCurrency(null);
            form.setDescription("  計程車 ");
            form.setNotes(" 到機場 ");
            UUID stop = UUID.randomUUID();
            form.setActivityId(stop);
            form.setSplitMethod("PERCENTAGE");
            form.getPercentages().put(ming.toString(), "60");
            form.getPercentages().put(mika.toString(), "40");

            CreateExpenseRequest request = form.toCreateRequest("交通", "USD");

            assertThat(request.getDescription()).isEqualTo("計程車");
            assertThat(request.getCurrency()).isEqualTo("USD");
            assertThat(request.getNote()).isEqualTo("到機場");
            assertThat(request.getActivityId()).isEqualTo(stop);
            assertThat(request.getSplitType()).isEqualTo(SplitType.PERCENTAGE);
            assertThat(request.getSplits()).hasSize(2);
            assertThat(request.getSplits().get(0).getPercentage()).isEqualByComparingTo("60");
            assertThat(request.getSplits().get(0).getAmount()).isNull();
        }

        @Test
        @DisplayName("by amount: one entry per person with an amount")
        void create_custom() {
            ExpenseForm form = form("4500");
            form.setSplitMethod("CUSTOM");
            form.getCustomAmounts().put(ming.toString(), "3,000");
            form.getCustomAmounts().put(mika.toString(), "1500");
            form.getCustomAmounts().put(daiki.toString(), "");

            List<CreateExpenseRequest.SplitRequest> splits = form.toCreateRequest("其他", "JPY").getSplits();

            assertThat(splits).extracting(CreateExpenseRequest.SplitRequest::getUserId).containsExactly(ming, mika);
            assertThat(splits.get(0).getAmount()).isEqualByComparingTo("3000");
            assertThat(splits.get(0).getPercentage()).isNull();
        }
    }

    @Nested
    @DisplayName("from")
    class From {

        @Test
        @DisplayName("an equally shared expense: its values, and the people who share it ticked")
        void from_equal() {
            ExpenseResponse expense = existing(SplitType.EQUAL, "4500", share(ming, "2250"), share(daiki, "2250"));
            UUID stop = UUID.randomUUID();
            expense.setActivityId(stop);

            ExpenseForm form = ExpenseForm.from(expense);

            assertThat(form.getAmount()).isEqualByComparingTo("4500");
            assertThat(form.getDescription()).isEqualTo("一蘭拉麵");
            assertThat(form.getCategory()).isEqualTo("FOOD");
            assertThat(form.getPayerId()).isEqualTo(ming);
            assertThat(form.getNotes()).isEqualTo("含服務費");
            assertThat(form.getActivityId()).isEqualTo(stop);
            assertThat(form.getSplitMethod()).isEqualTo("EQUAL");
            assertThat(form.getParticipantIds()).containsExactly(ming, daiki);
            assertThat(form.splitProblem(people)).isNull();
        }

        @Test
        @DisplayName("by percentage: worked out from the shares, adding up to exactly 100")
        void from_percentage() {
            ExpenseResponse expense = existing(SplitType.PERCENTAGE, "1000",
                    share(ming, "333.33"), share(mika, "333.33"), share(daiki, "333.34"));

            ExpenseForm form = ExpenseForm.from(expense);

            assertThat(form.getSplitMethod()).isEqualTo("PERCENTAGE");
            assertThat(form.getPercentages()).containsEntry(ming.toString(), "33.33")
                    .containsEntry(mika.toString(), "33.33").containsEntry(daiki.toString(), "33.34");
            assertThat(form.splitProblem(people)).isNull();
        }

        @Test
        @DisplayName("by amount, and by shares (which the form does not offer): the amounts, as plain numbers")
        void from_custom() {
            ExpenseResponse custom = existing(SplitType.CUSTOM, "4500", share(ming, "3000.00"), share(mika, "1500.00"));
            ExpenseForm form = ExpenseForm.from(custom);
            assertThat(form.getSplitMethod()).isEqualTo("CUSTOM");
            assertThat(form.getCustomAmounts()).containsEntry(ming.toString(), "3000").containsEntry(mika.toString(), "1500");
            assertThat(form.splitProblem(people)).isNull();

            ExpenseResponse byShares = existing(SplitType.SHARES, "4500", share(ming, "3000"), share(mika, "1500"));
            assertThat(ExpenseForm.from(byShares).getSplitMethod()).isEqualTo("CUSTOM");
        }

        @Test
        @DisplayName("an expense without splits or a way of sharing is an equally shared one with nobody ticked")
        void from_sparse() {
            ExpenseResponse bare = existing(null, "4500");
            bare.setSplits(null);
            bare.setCategory("something else");

            ExpenseForm form = ExpenseForm.from(bare);

            assertThat(form.getSplitMethod()).isEqualTo("EQUAL");
            assertThat(form.getParticipantIds()).isEmpty();
            assertThat(form.getCategory()).isEqualTo("OTHER");
        }
    }

    @Nested
    @DisplayName("toUpdateRequest")
    class Update {

        @Test
        @DisplayName("nothing about the money changed: neither the amount nor the shares are sent, so paid-back shares stay")
        void update_textOnly() {
            ExpenseResponse expense = existing(SplitType.EQUAL, "4500.00", share(ming, "2250"), share(mika, "2250"));
            ExpenseForm form = ExpenseForm.from(expense);
            form.setAmount(new BigDecimal("4500"));
            form.setDescription("一蘭拉麵 淺草店");
            form.setCategory("SHOPPING");
            form.setPayerId(mika);
            form.setExpenseDate(LocalDate.of(2026, 4, 11));
            form.setNotes("");

            UpdateExpenseRequest request = form.toUpdateRequest(expense, "購物");

            assertThat(request.getAmount()).isNull();
            assertThat(request.getSplits()).isNull();
            assertThat(request.getDescription()).isEqualTo("一蘭拉麵 淺草店");
            assertThat(request.getCategory()).isEqualTo("SHOPPING");
            assertThat(request.getPaidBy()).isEqualTo(mika);
            assertThat(request.getExpenseDate()).isEqualTo(LocalDate.of(2026, 4, 11));
            assertThat(request.getSplitType()).isNull();
            // an emptied note is cleared, not kept
            assertThat(request.getNote()).isEmpty();
        }

        @Test
        @DisplayName("the amount changed: it is sent, with the shares")
        void update_amount() {
            ExpenseResponse expense = existing(SplitType.EQUAL, "4500", share(ming, "2250"), share(mika, "2250"));
            ExpenseForm form = ExpenseForm.from(expense);
            form.setAmount(new BigDecimal("5000"));

            UpdateExpenseRequest request = form.toUpdateRequest(expense, "餐飲");

            assertThat(request.getAmount()).isEqualByComparingTo("5000");
            assertThat(request.getSplits()).extracting(CreateExpenseRequest.SplitRequest::getUserId).containsExactly(ming, mika);
        }

        @Test
        @DisplayName("who shares changed: the shares are sent, the amount is not")
        void update_people() {
            ExpenseResponse expense = existing(SplitType.EQUAL, "4500", share(ming, "2250"), share(mika, "2250"));
            ExpenseForm form = ExpenseForm.from(expense);
            form.setParticipantIds(List.of(ming, mika, daiki));

            UpdateExpenseRequest request = form.toUpdateRequest(expense, "餐飲");

            assertThat(request.getAmount()).isNull();
            assertThat(request.getSplits()).hasSize(3);
        }

        @Test
        @DisplayName("the same people ticked in another order is not a change")
        void update_sameOrderless() {
            ExpenseResponse expense = existing(SplitType.EQUAL, "4500", share(ming, "2250"), share(mika, "2250"));
            ExpenseForm form = ExpenseForm.from(expense);
            form.setParticipantIds(List.of(mika, ming));

            assertThat(form.toUpdateRequest(expense, "餐飲").getSplits()).isNull();
        }

        @Test
        @DisplayName("the way of sharing changed: the new shares are sent with their type")
        void update_method() {
            ExpenseResponse expense = existing(SplitType.EQUAL, "4500", share(ming, "2250"), share(mika, "2250"));
            ExpenseForm form = ExpenseForm.from(expense);
            form.setSplitMethod("CUSTOM");
            form.getCustomAmounts().put(ming.toString(), "3000");
            form.getCustomAmounts().put(mika.toString(), "1500");

            UpdateExpenseRequest request = form.toUpdateRequest(expense, "餐飲");

            assertThat(request.getSplitType()).isEqualTo(SplitType.CUSTOM);
            assertThat(request.getSplits()).hasSize(2);
            assertThat(request.getSplits().get(0).getAmount()).isEqualByComparingTo("3000");
        }

        @Test
        @DisplayName("percentages and amounts left as the form showed them are not a change; a changed value is")
        void update_valuesUnchanged() {
            ExpenseResponse byPercent = existing(SplitType.PERCENTAGE, "1000",
                    share(ming, "333.33"), share(mika, "333.33"), share(daiki, "333.34"));
            ExpenseForm percent = ExpenseForm.from(byPercent);
            assertThat(percent.toUpdateRequest(byPercent, "餐飲").getSplits()).isNull();
            percent.getPercentages().put(ming.toString(), "40");
            percent.getPercentages().put(mika.toString(), "26.66");
            assertThat(percent.toUpdateRequest(byPercent, "餐飲").getSplits()).hasSize(3);

            ExpenseResponse byAmount = existing(SplitType.CUSTOM, "4500", share(ming, "3000.00"), share(mika, "1500.00"));
            ExpenseForm custom = ExpenseForm.from(byAmount);
            custom.getCustomAmounts().put(ming.toString(), "3,000");
            assertThat(custom.toUpdateRequest(byAmount, "餐飲").getSplits()).isNull();
            custom.getCustomAmounts().put(ming.toString(), "2000");
            custom.getCustomAmounts().put(mika.toString(), "2500");
            assertThat(custom.toUpdateRequest(byAmount, "餐飲").getSplits()).hasSize(2);
        }

        @Test
        @DisplayName("an expense shared by shares (shown as amounts) stays by shares until its shares are changed")
        void update_byShares() {
            ExpenseResponse byShares = existing(SplitType.SHARES, "4500", share(ming, "3000"), share(mika, "1500"));
            ExpenseForm form = ExpenseForm.from(byShares);
            form.setDescription("超市");

            UpdateExpenseRequest untouched = form.toUpdateRequest(byShares, "其他");
            assertThat(untouched.getSplitType()).isNull();
            assertThat(untouched.getSplits()).isNull();

            form.getCustomAmounts().put(ming.toString(), "2500");
            form.getCustomAmounts().put(mika.toString(), "2000");
            UpdateExpenseRequest changed = form.toUpdateRequest(byShares, "其他");
            assertThat(changed.getSplitType()).isEqualTo(SplitType.CUSTOM);
            assertThat(changed.getSplits()).hasSize(2);
        }

        @Test
        @DisplayName("an emptied name falls back to the category; a note is trimmed")
        void update_fallbacks() {
            ExpenseResponse expense = existing(SplitType.EQUAL, "4500", share(ming, "4500"));
            ExpenseForm form = ExpenseForm.from(expense);
            form.setDescription("");
            form.setNotes("  改天再問  ");

            UpdateExpenseRequest request = form.toUpdateRequest(expense, "餐飲");

            assertThat(request.getDescription()).isEqualTo("餐飲");
            assertThat(request.getNote()).isEqualTo("改天再問");
        }
    }
}
