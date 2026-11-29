package com.wego.dto.request;

import com.wego.constant.ExpenseCategories;
import com.wego.entity.PersonalExpense;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

/**
 * The form that records or edits something a person spent on their own
 * (templates/expense/fragments.html, `personal-form`).
 *
 * Like the form for a shared expense, only the amount is needed: an expense without a name
 * is called after its category. The rate of a foreign currency is not asked for; the server
 * looks it up.
 *
 * @contract
 *   - invariant: a message says what to do, in the page's language; it is shown under the
 *                field it belongs to
 *   - calledBy: PersonalExpenseWebController
 */
@Data
public class PersonalExpenseForm {

    @NotNull(message = "請輸入金額。")
    @DecimalMin(value = "0.01", message = "金額要大於 0。")
    @Digits(integer = 10, fraction = 2, message = "金額最多 10 位數，小數最多 2 位。")
    private BigDecimal amount;

    @Pattern(regexp = "^[A-Z]{3}$", message = "請從清單裡重新選幣別。")
    private String currency;

    @Size(max = 200, message = "品項最多 200 個字，請寫短一點。")
    private String description;

    private String category = ExpenseCategories.OTHER;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate expenseDate;

    @Size(max = 500, message = "備註最多 500 個字，請寫短一點。")
    private String notes;

    /**
     * An empty form.
     *
     * @contract
     *   - post: no amount; the category is 其他
     *
     * @param currency the trip's currency
     * @param date the day of the expense, may be null
     * @return the form
     */
    public static PersonalExpenseForm blank(String currency, LocalDate date) {
        PersonalExpenseForm form = new PersonalExpenseForm();
        form.setCurrency(currency);
        form.setExpenseDate(date);
        return form;
    }

    /**
     * The form holding an expense as it is.
     *
     * @contract
     *   - pre: expense != null
     *   - post: the amount and the currency are what was typed, not the converted amount
     *   - post: a category the form does not offer is shown as 其他
     *
     * @param expense the expense
     * @return the form
     */
    public static PersonalExpenseForm from(PersonalExpense expense) {
        PersonalExpenseForm form = new PersonalExpenseForm();
        form.setAmount(expense.getAmount());
        form.setCurrency(expense.getCurrency());
        form.setDescription(expense.getDescription());
        form.setCategory(categoryOf(expense.getCategory()));
        form.setExpenseDate(expense.getExpenseDate());
        form.setNotes(expense.getNote());
        return form;
    }

    /**
     * One of the categories the form offers; anything else is 其他.
     *
     * @contract
     *   - post: never null; upper case; ignores the case and the spaces around what is handed in
     *
     * @param category what was stored or posted, may be null
     * @return a category of {@link ExpenseCategories#ALL}
     */
    public static String categoryOf(String category) {
        String upper = category == null ? "" : category.trim().toUpperCase(Locale.ROOT);
        return ExpenseCategories.ALL.contains(upper) ? upper : ExpenseCategories.OTHER;
    }

    /**
     * What the service needs to record the expense.
     *
     * @contract
     *   - post: an expense without a name is called `nameless`
     *   - post: no rate: the service looks it up
     *
     * @param nameless the name for an expense without one
     * @return the request
     */
    public CreatePersonalExpenseRequest toCreateRequest(String nameless) {
        return CreatePersonalExpenseRequest.builder()
                .description(nameOr(nameless))
                .amount(amount)
                .currency(currency)
                .category(categoryOf(category))
                .expenseDate(expenseDate)
                .note(blankToNull(notes))
                .build();
    }

    /**
     * What the service needs to change the expense.
     *
     * @contract
     *   - post: the currency is sent only when it changed — sending it makes the service
     *           look the rate up again, and an expense whose currency stayed keeps the rate
     *           it was recorded with
     *   - post: an emptied note is sent as an empty text (the service leaves a field that
     *           is null as it was)
     *   - post: an emptied date leaves the date as it was
     *
     * @param nameless the name for an expense without one
     * @param before the expense as it is stored
     * @return the request
     */
    public UpdatePersonalExpenseRequest toUpdateRequest(String nameless, PersonalExpense before) {
        boolean sameCurrency = currency == null || currency.equals(before.getCurrency());
        return UpdatePersonalExpenseRequest.builder()
                .description(nameOr(nameless))
                .amount(amount)
                .currency(sameCurrency ? null : currency)
                .category(categoryOf(category))
                .expenseDate(expenseDate)
                .note(notes == null ? "" : notes.trim())
                .build();
    }

    private String nameOr(String nameless) {
        return description == null || description.isBlank() ? nameless : description.trim();
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
