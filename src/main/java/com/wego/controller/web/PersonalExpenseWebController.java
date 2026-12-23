package com.wego.controller.web;

import com.wego.dto.request.PersonalExpenseForm;
import com.wego.dto.request.SetPersonalBudgetRequest;
import com.wego.dto.response.PersonalExpenseItemResponse;
import com.wego.dto.response.PersonalExpenseSummaryResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.PersonalExpense;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.exception.ValidationException;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.CategoryLook;
import com.wego.service.PersonalExpenseService;
import com.wego.service.PersonalExpenseViewHelper;
import com.wego.util.MoneyFormat;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * What a person spent on a trip themselves: their part of the shared expenses and what
 * they recorded for themselves, against their own budget.
 *
 * The page is the other side of the expense page (expense/personal.html, reached as
 * {@code …/expenses?tab=personal}). Recording, editing and the budget happen in the page's
 * sheet; each has an address that can be opened directly. A change answers an htmx request
 * with the list and the summary again ({@code expense/personal-fragments :: personal-update}).
 * The sample trip's copy is DemoPersonalExpenseController.
 *
 * @contract
 *   - invariant: every address needs a signed-in member of the trip; a member who can only
 *                look at the trip may still keep their own spending
 *   - invariant: a personal expense is seen and changed by the person who recorded it only
 *   - invariant: an htmx request gets a fragment, any other request the page or a redirect
 *   - invariant: no message of an exception is shown to the user
 */
@Slf4j
@Controller
@RequestMapping("/trips/{tripId}")
@RequiredArgsConstructor
public class PersonalExpenseWebController extends BaseWebController {

    public static final String VIEW = "expense/personal";
    public static final String UPDATE_FRAGMENT = "expense/personal-fragments :: personal-update";
    public static final String FORM_FRAGMENT = "expense/personal-fragments :: personal-form";
    public static final String BUDGET_FRAGMENT = "expense/personal-fragments :: budget-form";

    static final String NEW_TITLE = "記一筆自己的";
    static final String EDIT_TITLE = "編輯花費";
    static final String BUDGET_TITLE = "個人預算";

    /** The most a budget can be: what the column holds. */
    private static final BigDecimal BUDGET_MAX = new BigDecimal("9999999999.99");

    private final PersonalExpenseService personalExpenseService;
    private final PersonalExpenseViewHelper personalExpenseViewHelper;
    private final ViewerTime viewerTime;

    /**
     * The page of the viewer's own spending.
     *
     * @contract
     *   - post: the total against the budget, the spending by category and by day, and
     *           the rows day by day
     *   - post: when the figures cannot be loaded the page still opens and says so
     */
    @GetMapping(value = "/expenses", params = "tab=personal")
    public String showPersonal(@PathVariable UUID tripId,
                               @CurrentUser UserPrincipal principal,
                               HttpServletRequest request,
                               Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        addBoard(trip, user, null, request, model);
        return VIEW;
    }

    /**
     * The address the sample trip uses for the same page; here it leads to the page.
     *
     * @contract
     *   - post: a redirect to …/expenses?tab=personal
     */
    @GetMapping("/personal-expenses")
    public String toPersonal(@PathVariable UUID tripId) {
        return "redirect:" + page(tripId);
    }

    /**
     * The form that records a personal expense, in the sheet.
     *
     * @contract
     *   - post: the trip's currency; the date is today when the trip is under way,
     *           otherwise the trip's nearest day
     *   - post: htmx → the fragment; otherwise the page with the sheet open
     */
    @GetMapping("/personal-expenses/create")
    public String newExpense(@PathVariable UUID tripId,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        PersonalExpenseForm form = PersonalExpenseForm.blank(trip.getBaseCurrency(),
                PersonalExpenseViewHelper.dayFor(trip, viewerTime.today(request)));
        model.addAttribute("personalForm", form);
        return form(trip, user, form, null, NEW_TITLE, request, model);
    }

    /**
     * Records a personal expense.
     *
     * @contract
     *   - post: with something wrong, 200 and the form again, holding what was typed
     *   - post: an expense without a name is called after its category
     *   - post: saved: the page's content (htmx) or a redirect to the page
     */
    @PostMapping("/personal-expenses")
    public String createExpense(@PathVariable UUID tripId,
                                @Valid @ModelAttribute("personalForm") PersonalExpenseForm personalForm,
                                BindingResult binding,
                                @CurrentUser UserPrincipal principal,
                                HttpServletRequest request,
                                HttpServletResponse response,
                                Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        if (!check(personalForm, binding, trip, model)) {
            return form(trip, user, personalForm, null, NEW_TITLE, request, model);
        }
        PersonalExpenseItemResponse saved;
        try {
            saved = personalExpenseService.createPersonalExpense(user.getId(), tripId,
                    personalForm.toCreateRequest(nameless(personalForm)));
        } catch (ValidationException e) {
            showDayOutsideTheTrip(e, trip, model);
            return form(trip, user, personalForm, null, NEW_TITLE, request, model);
        }
        log.info("Personal expense {} recorded for trip {} by user {}", saved.getId(), tripId, user.getId());
        return saved(trip, user, saved.getId(), "已記一筆：" + named(saved), request, response, model);
    }

    /**
     * The form that edits a personal expense, in the sheet.
     *
     * @contract
     *   - pre: the expense is the viewer's own, on this trip; otherwise 404
     *   - post: htmx → the fragment; otherwise the page with the sheet open
     */
    @GetMapping("/personal-expenses/{expenseId}/edit")
    public String editExpense(@PathVariable UUID tripId,
                              @PathVariable UUID expenseId,
                              @CurrentUser UserPrincipal principal,
                              HttpServletRequest request,
                              Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        PersonalExpense expense = personalExpenseService.getPersonalExpenseById(expenseId, user.getId(), tripId);
        PersonalExpenseForm form = PersonalExpenseForm.from(expense);
        model.addAttribute("personalForm", form);
        return form(trip, user, form, expenseId, EDIT_TITLE, request, model);
    }

    /**
     * Saves the changes to a personal expense.
     *
     * @contract
     *   - pre: the expense is the viewer's own, on this trip; otherwise 404
     *   - post: with something wrong, 200 and the form again, holding what was typed
     *   - post: saved: the page's content (htmx) or a redirect to the page
     */
    @PostMapping("/personal-expenses/{expenseId}")
    public String updateExpense(@PathVariable UUID tripId,
                                @PathVariable UUID expenseId,
                                @Valid @ModelAttribute("personalForm") PersonalExpenseForm personalForm,
                                BindingResult binding,
                                @CurrentUser UserPrincipal principal,
                                HttpServletRequest request,
                                HttpServletResponse response,
                                Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        PersonalExpense before = personalExpenseService.getPersonalExpenseById(expenseId, user.getId(), tripId);
        if (!check(personalForm, binding, trip, model)) {
            return form(trip, user, personalForm, expenseId, EDIT_TITLE, request, model);
        }
        PersonalExpenseItemResponse saved;
        try {
            saved = personalExpenseService.updatePersonalExpense(expenseId, user.getId(),
                    personalForm.toUpdateRequest(nameless(personalForm), before));
        } catch (ValidationException e) {
            showDayOutsideTheTrip(e, trip, model);
            return form(trip, user, personalForm, expenseId, EDIT_TITLE, request, model);
        }
        log.info("Personal expense {} of trip {} updated by user {}", expenseId, tripId, user.getId());
        return saved(trip, user, expenseId, "已更新：" + named(saved), request, response, model);
    }

    /**
     * Deletes a personal expense.
     *
     * @contract
     *   - pre: the expense is the viewer's own, on this trip; otherwise 404
     *   - post: the page's content without it (htmx) or a redirect to the page
     */
    @PostMapping("/personal-expenses/{expenseId}/delete")
    public String deleteExpense(@PathVariable UUID tripId,
                                @PathVariable UUID expenseId,
                                @CurrentUser UserPrincipal principal,
                                HttpServletRequest request,
                                HttpServletResponse response,
                                Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        PersonalExpense expense = personalExpenseService.getPersonalExpenseById(expenseId, user.getId(), tripId);
        personalExpenseService.deletePersonalExpense(expenseId, user.getId());
        log.info("Personal expense {} of trip {} deleted by user {}", expenseId, tripId, user.getId());
        return saved(trip, user, null, "已刪除：" + expense.getDescription(), request, response, model);
    }

    /**
     * The form that sets the viewer's budget for the trip, in the sheet.
     *
     * @contract
     *   - post: holds the budget as it is, when there is one
     *   - post: htmx → the fragment; otherwise the page with the sheet open
     */
    @GetMapping("/personal-expenses/budget/edit")
    public String editBudget(@PathVariable UUID tripId,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        PersonalExpenseSummaryResponse summary = personalExpenseService.getPersonalSummary(user.getId(), tripId);
        String budget = summary.getBudget() != null ? summary.getBudget().stripTrailingZeros().toPlainString() : null;
        return budgetForm(trip, user, budget, null, request, model);
    }

    /**
     * Sets the viewer's budget for the trip.
     *
     * @contract
     *   - post: with something wrong, 200 and the form again, holding what was typed
     *   - post: saved: the page's content (htmx) or a redirect to the page
     */
    @PostMapping("/personal-expenses/budget")
    public String setBudget(@PathVariable UUID tripId,
                            @RequestParam(required = false) String budget,
                            @CurrentUser UserPrincipal principal,
                            HttpServletRequest request,
                            HttpServletResponse response,
                            Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        String typed = budget == null ? "" : budget.trim().replace(",", "");
        BigDecimal amount = null;
        String problem = null;
        if (typed.isEmpty()) {
            problem = "請輸入預算。";
        } else {
            try {
                amount = new BigDecimal(typed);
            } catch (NumberFormatException e) {
                problem = "預算請只填數字，例如 50000。";
            }
        }
        if (amount != null && amount.signum() <= 0) {
            problem = "預算要大於 0。";
        } else if (amount != null && (amount.compareTo(BUDGET_MAX) > 0 || amount.scale() > 2)) {
            problem = "預算最多 10 位數，小數最多 2 位。";
        }
        if (problem != null) {
            return budgetForm(trip, user, budget, problem, request, model);
        }
        personalExpenseService.setPersonalBudget(tripId, user.getId(), SetPersonalBudgetRequest.builder().budget(amount).build());
        log.info("Personal budget of trip {} set by user {}", tripId, user.getId());
        return saved(trip, user, null, "預算設成 " + MoneyFormat.format(amount, trip.getBaseCurrency()),
                request, response, model);
    }

    private static String page(UUID tripId) {
        return "/trips/" + tripId + "/expenses?tab=personal";
    }

    private static String nameless(PersonalExpenseForm form) {
        return CategoryLook.ofExpense(PersonalExpenseForm.categoryOf(form.getCategory())).label();
    }

    private static String named(PersonalExpenseItemResponse expense) {
        return expense.getDescription() + " " + MoneyFormat.format(expense.getOriginalAmount(), expense.getOriginalCurrency());
    }

    /**
     * The one thing the service checks that the form could get wrong is the day; that is
     * shown at the date. Anything else it refuses is not the form's to explain.
     *
     * @contract
     *   - post: a day outside the trip: the model has expenseDateError
     *   - throws: the exception itself when it is about something else
     */
    private void showDayOutsideTheTrip(ValidationException refused, TripResponse trip, Model model) {
        if (!PersonalExpenseService.DATE_OUTSIDE_TRIP.equals(refused.getErrorCode())) {
            throw refused;
        }
        model.addAttribute("expenseDateError", outsideTheTrip(trip));
    }

    private static String outsideTheTrip(TripResponse trip) {
        String period = PersonalExpenseViewHelper.period(trip);
        return period != null ? "日期要在行程期間內（" + period + "）。" : "日期要在行程期間內。";
    }

    /**
     * Checks what the annotations cannot (the day is one of the trip's) and puts each
     * field's message in the model.
     *
     * @return true when the form can be saved
     */
    private boolean check(PersonalExpenseForm form, BindingResult binding, TripResponse trip, Model model) {
        if (form.getCurrency() == null || form.getCurrency().isBlank()) {
            form.setCurrency(trip.getBaseCurrency());
        }
        if (!binding.hasFieldErrors("expenseDate") && !PersonalExpenseViewHelper.inTrip(trip, form.getExpenseDate())) {
            binding.rejectValue("expenseDate", "outside", outsideTheTrip(trip));
        }
        for (FieldError error : binding.getFieldErrors()) {
            String key = error.getField() + "Error";
            if (model.containsAttribute(key)) {
                continue;
            }
            String message = switch (error.getField()) {
                case "amount" -> error.isBindingFailure() ? "金額請只填數字，例如 4500。" : error.getDefaultMessage();
                case "expenseDate" -> error.isBindingFailure() ? "日期請重新選一次。" : error.getDefaultMessage();
                default -> error.isBindingFailure() ? "這一欄的內容無法辨識，請重新填。" : error.getDefaultMessage();
            };
            model.addAttribute(key, message);
        }
        return !binding.hasErrors();
    }

    /** What the page needs, for the page itself and for every answer that renders its content again. */
    private void addBoard(TripResponse trip, User user, UUID fresh, HttpServletRequest request, Model model) {
        UUID tripId = trip.getId();
        String base = "/trips/" + tripId;
        List<PersonalExpenseItemResponse> items = null;
        PersonalExpenseSummaryResponse summary = null;
        try {
            items = personalExpenseService.getPersonalExpenses(user.getId(), tripId);
            summary = personalExpenseService.getPersonalSummary(user.getId(), tripId);
        } catch (ForbiddenException | ResourceNotFoundException e) {
            throw e;
        } catch (RuntimeException e) {
            // The page still opens, and says that the figures could not be loaded
            log.error("Failed to load the personal expenses of trip {}", tripId, e);
            items = null;
        }
        model.addAttribute("trip", trip);
        model.addAttribute("board", personalExpenseViewHelper.board(trip, items, summary, base, fresh,
                viewerTime.today(request)));
        model.addAttribute("tripBase", base);
        model.addAttribute("personalHref", page(tripId));
        model.addAttribute("personalBase", base + "/personal-expenses");
    }

    private String form(TripResponse trip, User user, PersonalExpenseForm form, UUID expenseId, String title,
                        HttpServletRequest request, Model model) {
        String base = "/trips/" + trip.getId() + "/personal-expenses";
        model.addAttribute("formView", personalExpenseViewHelper.form(trip, form));
        model.addAttribute("formAction", expenseId == null ? base : base + "/" + expenseId);
        model.addAttribute("deleteHref", expenseId == null ? null : base + "/" + expenseId + "/delete");
        model.addAttribute("pageHref", page(trip.getId()));
        openSheet(model, FORM_FRAGMENT, title, page(trip.getId()));
        if (isHtmx(request)) {
            return FORM_FRAGMENT;
        }
        addBoard(trip, user, null, request, model);
        return VIEW;
    }

    private String budgetForm(TripResponse trip, User user, String budget, String problem,
                              HttpServletRequest request, Model model) {
        model.addAttribute("trip", trip);
        model.addAttribute("budgetValue", budget);
        model.addAttribute("budgetError", problem);
        model.addAttribute("formAction", "/trips/" + trip.getId() + "/personal-expenses/budget");
        model.addAttribute("pageHref", page(trip.getId()));
        openSheet(model, BUDGET_FRAGMENT, BUDGET_TITLE, page(trip.getId()));
        if (isHtmx(request)) {
            return BUDGET_FRAGMENT;
        }
        addBoard(trip, user, null, request, model);
        return VIEW;
    }

    private String saved(TripResponse trip, User user, UUID fresh, String message,
                         HttpServletRequest request, HttpServletResponse response, Model model) {
        if (!isHtmx(request)) {
            return redirectWithSuccess(page(trip.getId()), message);
        }
        addBoard(trip, user, fresh, request, model);
        response.setHeader("HX-Retarget", "#personal-list");
        response.setHeader("HX-Reswap", "outerHTML");
        sheetDone(response, message);
        return UPDATE_FRAGMENT;
    }
}
