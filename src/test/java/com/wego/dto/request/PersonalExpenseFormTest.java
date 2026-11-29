package com.wego.dto.request;

import com.wego.entity.PersonalExpense;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The form of a personal expense: what it holds, what it asks of the service, its messages.
 */
class PersonalExpenseFormTest {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();
    private static final LocalDate DAY = LocalDate.of(2026, 4, 11);

    private static PersonalExpense stored() {
        return PersonalExpense.builder()
                .id(UUID.randomUUID()).userId(UUID.randomUUID()).tripId(UUID.randomUUID())
                .description("藥妝").amount(new BigDecimal("60.00")).currency("USD").exchangeRate(new BigDecimal("150"))
                .category("SHOPPING").expenseDate(DAY).note("送人的").build();
    }

    @Test
    @DisplayName("blank: the trip's currency and the day handed in; the category is 其他")
    void blank() {
        PersonalExpenseForm form = PersonalExpenseForm.blank("JPY", DAY);

        assertThat(form.getCurrency()).isEqualTo("JPY");
        assertThat(form.getExpenseDate()).isEqualTo(DAY);
        assertThat(form.getCategory()).isEqualTo("OTHER");
        assertThat(form.getAmount()).isNull();
    }

    @Test
    @DisplayName("from: holds the expense as it is stored; a category the form does not offer is 其他")
    void from() {
        PersonalExpense expense = stored();
        PersonalExpenseForm form = PersonalExpenseForm.from(expense);

        assertThat(form.getAmount()).isEqualByComparingTo("60");
        assertThat(form.getCurrency()).isEqualTo("USD");
        assertThat(form.getDescription()).isEqualTo("藥妝");
        assertThat(form.getCategory()).isEqualTo("SHOPPING");
        assertThat(form.getExpenseDate()).isEqualTo(DAY);
        assertThat(form.getNotes()).isEqualTo("送人的");

        expense.setCategory("souvenir");
        assertThat(PersonalExpenseForm.from(expense).getCategory()).isEqualTo("OTHER");
        expense.setCategory(null);
        assertThat(PersonalExpenseForm.from(expense).getCategory()).isEqualTo("OTHER");
        assertThat(PersonalExpenseForm.categoryOf(" food ")).isEqualTo("FOOD");
    }

    @Test
    @DisplayName("recording: an expense without a name takes the one handed in; no rate is sent; an empty note is none")
    void toCreateRequest() {
        PersonalExpenseForm form = PersonalExpenseForm.blank("JPY", DAY);
        form.setAmount(new BigDecimal("4500"));
        form.setDescription("   ");
        form.setCategory("FOOD");
        form.setNotes("  ");

        CreatePersonalExpenseRequest request = form.toCreateRequest("餐飲");

        assertThat(request.getDescription()).isEqualTo("餐飲");
        assertThat(request.getAmount()).isEqualByComparingTo("4500");
        assertThat(request.getCurrency()).isEqualTo("JPY");
        assertThat(request.getCategory()).isEqualTo("FOOD");
        assertThat(request.getExpenseDate()).isEqualTo(DAY);
        assertThat(request.getExchangeRate()).isNull();
        assertThat(request.getNote()).isNull();

        form.setDescription(" 一蘭拉麵 ");
        form.setNotes(" 加麵 ");
        assertThat(form.toCreateRequest("餐飲").getDescription()).isEqualTo("一蘭拉麵");
        assertThat(form.toCreateRequest("餐飲").getNote()).isEqualTo("加麵");
    }

    @Test
    @DisplayName("editing: the currency is sent only when it changed, so the rate stays; an emptied note is sent as empty")
    void toUpdateRequest() {
        PersonalExpense before = stored();
        PersonalExpenseForm form = PersonalExpenseForm.from(before);
        form.setAmount(new BigDecimal("75"));
        form.setNotes("");

        UpdatePersonalExpenseRequest same = form.toUpdateRequest("購物", before);
        assertThat(same.getCurrency()).isNull();
        assertThat(same.getExchangeRate()).isNull();
        assertThat(same.getAmount()).isEqualByComparingTo("75");
        assertThat(same.getDescription()).isEqualTo("藥妝");
        assertThat(same.getNote()).isEmpty();
        assertThat(same.getExpenseDate()).isEqualTo(DAY);

        form.setCurrency("JPY");
        form.setDescription("");
        UpdatePersonalExpenseRequest changed = form.toUpdateRequest("購物", before);
        assertThat(changed.getCurrency()).isEqualTo("JPY");
        assertThat(changed.getDescription()).isEqualTo("購物");
    }

    @Test
    @DisplayName("the messages say what to do")
    void messages() {
        PersonalExpenseForm form = PersonalExpenseForm.blank("JPY", DAY);
        assertThat(VALIDATOR.validate(form)).extracting(violation -> violation.getMessage()).containsExactly("請輸入金額。");

        form.setAmount(BigDecimal.ZERO);
        assertThat(VALIDATOR.validate(form)).extracting(violation -> violation.getMessage()).containsExactly("金額要大於 0。");

        form.setAmount(new BigDecimal("12.345"));
        assertThat(VALIDATOR.validate(form)).extracting(violation -> violation.getMessage())
                .containsExactly("金額最多 10 位數，小數最多 2 位。");

        form.setAmount(new BigDecimal("100"));
        form.setCurrency("yen");
        form.setDescription("字".repeat(201));
        form.setNotes("字".repeat(501));
        assertThat(VALIDATOR.validate(form)).extracting(violation -> violation.getMessage())
                .containsExactlyInAnyOrder("請從清單裡重新選幣別。", "品項最多 200 個字，請寫短一點。", "備註最多 500 個字，請寫短一點。");

        form.setCurrency("USD");
        form.setDescription(null);
        form.setNotes(null);
        form.setExpenseDate(null);
        assertThat(VALIDATOR.validate(form)).isEmpty();
    }
}
