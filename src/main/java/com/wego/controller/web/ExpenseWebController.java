package com.wego.controller.web;

import com.wego.dto.request.ExpenseForm;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.ActivityService;
import com.wego.service.CategoryLook;
import com.wego.service.ExpenseService;
import com.wego.service.ExpenseChartViewHelper;
import com.wego.service.ExpenseViewHelper;
import com.wego.service.SettlementService;
import com.wego.service.StatisticsService;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The expenses a trip shares (templates/expense/list.html).
 *
 * The page is the summary and the list. An expense's details and the form that records or
 * edits one open in the page's sheet, each at its own address (docs/CONTRIB.md, 「抽屜有
 * 網址」): an htmx request gets the sheet's content alone, any other request gets the list
 * with the sheet open. Recording, editing and deleting answer an htmx request with the
 * list and the summary again (expense/fragments :: list-update) and any other request with
 * a redirect to the list.
 *
 * The statistics open in the sheet too. The viewer's own spending (`?tab=personal`) is
 * PersonalExpenseWebController; settling is SettlementWebController.
 *
 * @contract
 *   - pre: the user is signed in (others are redirected to /login)
 *   - invariant: a trip the user cannot see is answered like one that does not exist
 *   - invariant: an expense of another trip is answered like one that does not exist
 *   - invariant: every write needs the right to edit the trip (403 otherwise)
 *   - calls: ExpenseService, SettlementService, StatisticsService, ActivityService,
 *            ExpenseViewHelper, ExpenseChartViewHelper
 *   - calledBy: the browser
 */
@Controller
@RequestMapping("/trips/{tripId}/expenses")
@RequiredArgsConstructor
@Slf4j
public class ExpenseWebController extends BaseWebController {

    static final String LIST_VIEW = "expense/list";
    static final String LIST_UPDATE_FRAGMENT = "expense/fragments :: list-update";
    static final String FORM_FRAGMENT = "expense/fragments :: expense-form";
    static final String DETAIL_FRAGMENT = "expense/fragments :: detail";
    static final String STATS_FRAGMENT = "expense/fragments :: stats";

    private static final String NEW_TITLE = "記一筆";
    private static final String EDIT_TITLE = "編輯這筆花費";

    private final ExpenseService expenseService;
    private final ActivityService activityService;
    private final ExpenseViewHelper expenseViewHelper;
    private final ExpenseChartViewHelper expenseChartViewHelper;
    private final StatisticsService statisticsService;
    private final SettlementService settlementService;
    private final ViewerTime viewerTime;

    /**
     * The expense page.
     *
     * @contract
     *   - post: the summary (total, the viewer's balance, how many payments would settle
     *           the trip) and the expenses day by day
     *   - invariant: …/expenses?tab=personal is the viewer's own spending:
     *                PersonalExpenseWebController
     *   - calls: ExpenseService#getExpensesByTrip, SettlementService#calculateSettlement
     */
    @GetMapping
    public String showExpenses(@PathVariable UUID tripId,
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
        // An open page asking again (X-WeGo-Refresh): the list and the totals
        return isRefresh(request) ? LIST_UPDATE_FRAGMENT : LIST_VIEW;
    }

    /**
     * The form that records an expense, in the sheet.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: the viewer paid, everyone shares, the date is today
     *   - post: with activityId (a stop of this trip), the expense belongs to that stop
     *           and takes its date; a stop that is not this trip's is ignored
     *   - invariant: /create is the address the pages link to; /new is the same form
     */
    @GetMapping({"/create", "/new"})
    public String newExpense(@PathVariable UUID tripId,
                             @RequestParam(required = false) UUID activityId,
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
        requireEdit(trip, user);
        ExpenseForm form = ExpenseForm.blank(trip.getBaseCurrency(), viewerTime.today(request), user.getId(),
                expenseViewHelper.peopleOf(trip));
        ActivityResponse stop = stopOf(tripId, activityId, user);
        if (stop != null) {
            form.setActivityId(stop.getId());
            if (trip.getStartDate() != null && stop.getDay() > 0) {
                form.setExpenseDate(trip.getStartDate().plusDays(stop.getDay() - 1L));
            }
        }
        model.addAttribute("expenseForm", form);
        return form(trip, user, form, null, NEW_TITLE, request, model);
    }

    /**
     * Records an expense.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: with something wrong, 200 and the form again, holding what was typed
     *   - post: an expense without a name is called after its category
     *   - post: saved: the list and the summary (htmx) or a redirect to the list
     *   - calls: ExpenseService#createExpense
     */
    @PostMapping
    public String createExpense(@PathVariable UUID tripId,
                                @Valid @ModelAttribute("expenseForm") ExpenseForm expenseForm,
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
        requireEdit(trip, user);
        if (stopOf(tripId, expenseForm.getActivityId(), user) == null) {
            expenseForm.setActivityId(null);
        }
        if (!check(expenseForm, binding, trip, model)) {
            return form(trip, user, expenseForm, null, NEW_TITLE, request, model);
        }
        ExpenseResponse expense = expenseService.createExpense(tripId,
                expenseForm.toCreateRequest(nameless(expenseForm), trip.getBaseCurrency()), user.getId());
        log.info("Expense {} recorded for trip {} by user {}", expense.getId(), tripId, user.getId());
        return saved(trip, user, expense.getId(), "已記一筆：" + named(expense), request, response, model);
    }

    /**
     * An expense's details, in the sheet.
     *
     * @contract
     *   - calls: ExpenseService#getExpense
     */
    @GetMapping("/{expenseId}")
    public String showExpense(@PathVariable UUID tripId,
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
        ExpenseResponse expense = expenseOf(tripId, expenseId, user);
        TripResponse.MemberSummary member = findCurrentMember(trip, user.getId());
        ActivityResponse stop = stopOf(tripId, expense.getActivityId(), user);
        String base = tripBase(tripId);
        ExpenseViewHelper.Detail detail = expenseViewHelper.detail(trip, expense,
                stop != null && stop.getPlace() != null ? stop.getPlace().getName() : null,
                user.getId(), canEdit(member), isOwner(member), base);
        model.addAttribute("expense", detail);
        model.addAttribute("tripBase", base);
        model.addAttribute("canEdit", canEdit(member));
        openSheet(model, DETAIL_FRAGMENT, detail.title(), detail.listHref());
        if (isHtmx(request)) {
            return DETAIL_FRAGMENT;
        }
        addBoard(trip, user, null, request, model);
        return LIST_VIEW;
    }

    /**
     * The form that edits an expense, in the sheet.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - calls: ExpenseService#getExpense
     */
    @GetMapping("/{expenseId}/edit")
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
        requireEdit(trip, user);
        ExpenseForm form = ExpenseForm.from(expenseOf(tripId, expenseId, user));
        model.addAttribute("expenseForm", form);
        return form(trip, user, form, expenseId, EDIT_TITLE, request, model);
    }

    /**
     * Saves an expense.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: with something wrong, 200 and the form again, holding what was typed
     *   - post: the shares are worked out again only when the amount or the way of
     *           sharing changed (ExpenseForm#toUpdateRequest)
     *   - calls: ExpenseService#updateExpense
     */
    @PostMapping("/{expenseId}")
    public String updateExpense(@PathVariable UUID tripId,
                                @PathVariable UUID expenseId,
                                @Valid @ModelAttribute("expenseForm") ExpenseForm expenseForm,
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
        requireEdit(trip, user);
        ExpenseResponse existing = expenseOf(tripId, expenseId, user);
        expenseForm.setActivityId(existing.getActivityId());
        if (!check(expenseForm, binding, trip, model)) {
            return form(trip, user, expenseForm, expenseId, EDIT_TITLE, request, model);
        }
        expenseService.updateExpense(expenseId, expenseForm.toUpdateRequest(existing, nameless(expenseForm)), user.getId());
        log.info("Expense {} of trip {} edited by user {}", expenseId, tripId, user.getId());
        return saved(trip, user, expenseId, "已儲存這筆花費", request, response, model);
    }

    /**
     * Deletes an expense.
     *
     * @contract
     *   - pre: the user recorded the expense or owns the trip (checked by the service;
     *          403 otherwise)
     *   - post: the list and the summary (htmx) or a redirect to the list
     *   - calls: ExpenseService#deleteExpense
     */
    @PostMapping("/{expenseId}/delete")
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
        expenseOf(tripId, expenseId, user);
        expenseService.deleteExpense(expenseId, user.getId());
        log.info("Expense {} of trip {} deleted by user {}", expenseId, tripId, user.getId());
        return saved(trip, user, null, "已刪除這筆花費", request, response, model);
    }

    /**
     * The trip's statistics, in the sheet: where the money went, how much each day, who paid
     * up front.
     *
     * @contract
     *   - pre: the user is a member of the trip
     *   - post: htmx → the fragment; otherwise the expense page with the sheet open
     *   - post: a part whose figures could not be worked out is left out; the others show
     *   - calls: StatisticsService#getCategoryBreakdown, #getTrend, #getMemberStatistics
     */
    @GetMapping("/statistics")
    public String showStatistics(@PathVariable UUID tripId,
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
        UUID userId = user.getId();
        model.addAttribute("stats", expenseChartViewHelper.stats(
                figures("categories", tripId, () -> statisticsService.getCategoryBreakdown(tripId, userId)),
                figures("trend", tripId, () -> statisticsService.getTrend(tripId, userId)),
                figures("members", tripId, () -> statisticsService.getMemberStatistics(tripId, userId)),
                trip, viewerTime.today(request)));
        openSheet(model, STATS_FRAGMENT, "統計", tripBase(tripId) + "/expenses");
        if (isHtmx(request)) {
            return STATS_FRAGMENT;
        }
        addBoard(trip, user, null, request, model);
        return LIST_VIEW;
    }

    /** One set of figures; null (and a line in the log) when it cannot be worked out. */
    private <T> T figures(String what, UUID tripId, java.util.function.Supplier<T> source) {
        try {
            return source.get();
        } catch (ForbiddenException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Failed to load the {} statistics of trip {}", what, tripId, e);
            return null;
        }
    }

    private static String tripBase(UUID tripId) {
        return "/trips/" + tripId;
    }

    private void requireEdit(TripResponse trip, User user) {
        if (!canEdit(findCurrentMember(trip, user.getId()))) {
            throw new ForbiddenException("No permission to edit this trip");
        }
    }

    /** The expense, when it is one of this trip's. */
    private ExpenseResponse expenseOf(UUID tripId, UUID expenseId, User user) {
        ExpenseResponse expense = expenseService.getExpense(expenseId, user.getId());
        if (!tripId.equals(expense.getTripId())) {
            throw new ResourceNotFoundException("Expense", expenseId.toString());
        }
        return expense;
    }

    /** The stop an expense names, when it is one of this trip's; null otherwise. */
    private ActivityResponse stopOf(UUID tripId, UUID activityId, User user) {
        if (activityId == null) {
            return null;
        }
        try {
            ActivityResponse stop = activityService.getActivity(activityId, user.getId());
            return tripId.equals(stop.getTripId()) ? stop : null;
        } catch (ResourceNotFoundException | ForbiddenException e) {
            // The stop was deleted, or is someone else's: the expense simply has no stop
            return null;
        }
    }

    /** What an expense without a name is called: its category. */
    private static String nameless(ExpenseForm form) {
        return CategoryLook.ofExpense(ExpenseForm.categoryOf(form.getCategory())).label();
    }

    private static String named(ExpenseResponse expense) {
        return expense.getDescription() + " " + MoneyFormat.format(expense.getAmount(), expense.getCurrency());
    }

    /**
     * Checks what the annotations cannot: the payer and the people sharing are on the trip,
     * and the shares add up. Puts each field's message in the model.
     *
     * @return true when the form can be saved
     */
    private boolean check(ExpenseForm form, BindingResult binding, TripResponse trip, Model model) {
        if (form.getCurrency() == null || form.getCurrency().isBlank()) {
            form.setCurrency(trip.getBaseCurrency());
        }
        Set<UUID> people = expenseViewHelper.peopleOf(trip);
        if (!binding.hasFieldErrors("payerId") && !people.contains(form.getPayerId())) {
            binding.rejectValue("payerId", "outside", "先付的人已經不在行程裡，請重新選。");
        }
        boolean sharesReadable = binding.getFieldErrors().stream()
                .noneMatch(error -> isShareField(error.getField()));
        String problem = sharesReadable ? form.splitProblem(people) : "分攤的內容無法辨識，請重新填。";
        if (problem != null) {
            model.addAttribute("splitError", problem);
        }
        for (FieldError error : binding.getFieldErrors()) {
            if (isShareField(error.getField())) {
                continue;
            }
            String key = error.getField() + "Error";
            if (model.containsAttribute(key)) {
                continue;
            }
            String message = switch (error.getField()) {
                case "amount" -> error.isBindingFailure() ? "金額請只填數字，例如 4500。" : error.getDefaultMessage();
                case "payerId" -> error.isBindingFailure() ? "請重新選這筆是誰先付的。" : error.getDefaultMessage();
                case "expenseDate" -> "日期請重新選一次。";
                default -> error.isBindingFailure() ? "這一欄的內容無法辨識，請重新填。" : error.getDefaultMessage();
            };
            model.addAttribute(key, message);
        }
        return !binding.hasErrors() && problem == null;
    }

    private static boolean isShareField(String field) {
        return field.startsWith("participantIds") || field.startsWith("percentages") || field.startsWith("customAmounts")
                || field.equals("splitMethod");
    }

    /** What the page needs, for the page itself and for every answer that renders the list again. */
    private void addBoard(TripResponse trip, User user, UUID fresh, HttpServletRequest request, Model model) {
        UUID tripId = trip.getId();
        List<ExpenseResponse> expenses = expenseService.getExpensesByTrip(tripId, user.getId());
        SettlementResponse settlement = settlementService.calculateSettlement(tripId, user.getId());
        String base = tripBase(tripId);
        model.addAttribute("trip", trip);
        model.addAttribute("board", expenseViewHelper.board(trip, expenses, settlement, user.getId(), base, fresh,
                viewerTime.today(request), viewerTime.zone(request)));
        model.addAttribute("canEdit", canEdit(findCurrentMember(trip, user.getId())));
        model.addAttribute("tripBase", base);
        model.addAttribute("personalHref", base + "/expenses?tab=personal");
        model.addAttribute("settleHref", base + "/settlement");
        model.addAttribute("statsHref", base + "/expenses/statistics");
    }

    private String form(TripResponse trip, User user, ExpenseForm form, UUID expenseId, String title,
                        HttpServletRequest request, Model model) {
        String base = tripBase(trip.getId());
        String list = base + "/expenses";
        ActivityResponse stop = stopOf(trip.getId(), form.getActivityId(), user);
        model.addAttribute("formView", expenseViewHelper.form(trip, form));
        model.addAttribute("formAction", expenseId == null ? list : list + "/" + expenseId);
        model.addAttribute("editingId", expenseId);
        model.addAttribute("stopName", stop != null && stop.getPlace() != null ? stop.getPlace().getName() : null);
        model.addAttribute("listHref", list);
        model.addAttribute("tripBase", base);
        openSheet(model, FORM_FRAGMENT, title, list);
        if (isHtmx(request)) {
            return FORM_FRAGMENT;
        }
        addBoard(trip, user, null, request, model);
        return LIST_VIEW;
    }

    private String saved(TripResponse trip, User user, UUID fresh, String message,
                         HttpServletRequest request, HttpServletResponse response, Model model) {
        if (!isHtmx(request)) {
            return redirectWithSuccess(tripBase(trip.getId()) + "/expenses", message);
        }
        addBoard(trip, user, fresh, request, model);
        response.setHeader("HX-Retarget", "#expense-list");
        response.setHeader("HX-Reswap", "outerHTML");
        sheetDone(response, message);
        return LIST_UPDATE_FRAGMENT;
    }
}
