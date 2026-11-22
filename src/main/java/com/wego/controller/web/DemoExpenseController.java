package com.wego.controller.web;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.TripResponse;
import com.wego.exception.ResourceNotFoundException;
import com.wego.service.DemoDataProvider;
import com.wego.service.ExpenseChartViewHelper;
import com.wego.service.ExpenseViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.LocalDate;
import java.util.UUID;

/**
 * The shared expenses of the sample trip, for visitors who are not signed in.
 *
 * The same templates and the same view helper as {@link ExpenseWebController}; only where
 * the expenses come from differs. There is nothing to write to: the forms' addresses do not
 * exist here, and the page answers a tap on one with the sign-in prompt (js/lib/demo.js).
 *
 * @contract
 *   - pre: none (no sign-in)
 *   - post: the balance shown is the sample trip's first member's
 *   - calls: DemoDataProvider, ExpenseViewHelper
 */
@Controller
@RequestMapping("/demo/trip/expenses")
@RequiredArgsConstructor
public class DemoExpenseController extends DemoWebController {

    private final DemoDataProvider demoDataProvider;
    private final ExpenseViewHelper expenseViewHelper;
    private final ExpenseChartViewHelper expenseChartViewHelper;
    private final ViewerTime viewerTime;

    /**
     * The expense page.
     */
    @GetMapping
    public String listDemoExpenses(HttpServletRequest request, Model model) {
        addBoard(demoDataProvider.on(viewerTime.today(request)), request, model);
        return ExpenseWebController.LIST_VIEW;
    }

    /**
     * An expense's details, in the sheet.
     *
     * @contract
     *   - post: 404 for an expense the sample trip does not have
     */
    @GetMapping("/{expenseId}")
    public String showDemoExpense(@PathVariable UUID expenseId,
                                  HttpServletRequest request,
                                  Model model) {
        DemoDataProvider demo = demoDataProvider.on(viewerTime.today(request));
        ExpenseResponse expense = demo.getExpense(expenseId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense", expenseId.toString()));
        TripResponse trip = demo.getDemoTrip();
        String stopName = expense.getActivityId() == null ? null
                : demo.getActivity(expense.getActivityId())
                        .map(ActivityResponse::getPlace)
                        .map(place -> place.getName())
                        .orElse(null);
        ExpenseViewHelper.Detail detail = expenseViewHelper.detail(trip, expense, stopName, viewerOf(trip), true, true, TRIP_BASE);
        addDemoTrip(model, trip);
        model.addAttribute("expense", detail);
        model.addAttribute("sheetView", ExpenseWebController.DETAIL_FRAGMENT);
        model.addAttribute("sheetTitle", detail.title());
        model.addAttribute("sheetCloseHref", detail.listHref());
        if (isHtmx(request)) {
            return ExpenseWebController.DETAIL_FRAGMENT;
        }
        addBoard(demo, request, model);
        return ExpenseWebController.LIST_VIEW;
    }

    /**
     * The sample trip's statistics, in the sheet.
     *
     * @contract
     *   - post: htmx → the fragment; otherwise the expense page with the sheet open
     *   - calls: ExpenseChartViewHelper#statsOf
     */
    @GetMapping("/statistics")
    public String showDemoStatistics(HttpServletRequest request, Model model) {
        LocalDate today = viewerTime.today(request);
        DemoDataProvider demo = demoDataProvider.on(today);
        TripResponse trip = demo.getDemoTrip();
        addDemoTrip(model, trip);
        model.addAttribute("stats", expenseChartViewHelper.statsOf(demo.getDemoExpenses(), trip, today));
        model.addAttribute("sheetView", ExpenseWebController.STATS_FRAGMENT);
        model.addAttribute("sheetTitle", "統計");
        model.addAttribute("sheetCloseHref", TRIP_BASE + "/expenses");
        if (isHtmx(request)) {
            return ExpenseWebController.STATS_FRAGMENT;
        }
        addBoard(demo, request, model);
        return ExpenseWebController.LIST_VIEW;
    }

    private void addBoard(DemoDataProvider demo, HttpServletRequest request, Model model) {
        TripResponse trip = demo.getDemoTrip();
        LocalDate today = viewerTime.today(request);
        addDemoTrip(model, trip);
        model.addAttribute("board", expenseViewHelper.board(trip, demo.getDemoExpenses(), demo.getDemoSettlement(),
                viewerOf(trip), TRIP_BASE, null, today, viewerTime.zone(request)));
        model.addAttribute("personalHref", TRIP_BASE + "/personal-expenses");
        model.addAttribute("settleHref", TRIP_BASE + "/settlement");
        model.addAttribute("statsHref", TRIP_BASE + "/expenses/statistics");
    }

    /** The visitor sees the sample trip as its first member does. */
    private static UUID viewerOf(TripResponse trip) {
        return trip.getMembers() != null && !trip.getMembers().isEmpty() ? trip.getMembers().get(0).getUserId() : null;
    }

    private static boolean isHtmx(HttpServletRequest request) {
        return "true".equals(request.getHeader("HX-Request"));
    }
}
