package com.wego.controller.web;

import com.wego.dto.response.TripResponse;
import com.wego.service.DemoDataProvider;
import com.wego.service.MemberViewHelper;
import com.wego.service.TripOverviewViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.LocalDateTime;

/**
 * The overview of the demo trip, and its members' sheet (no sign-in needed).
 *
 * The same template and the same view model as {@link TripController#showTripDetail}; only
 * the trip comes from {@link DemoDataProvider}. The demo trip always began the day before,
 * so the overview shows a trip that is under way: the stop one would be at now, the next
 * one, what was spent today.
 *
 * @contract
 *   - pre: No authentication required
 *   - post: Renders trip/view with the demo trip
 *   - calls: DemoDataProvider, TripOverviewViewHelper, MemberViewHelper, ViewerTime
 */
@Controller
@RequestMapping("/demo/trip")
@RequiredArgsConstructor
public class DemoTripController extends DemoWebController {

    private final DemoDataProvider demoDataProvider;
    private final TripOverviewViewHelper tripOverviewViewHelper;
    private final MemberViewHelper memberViewHelper;
    private final ViewerTime viewerTime;

    /**
     * @contract
     *   - post: returns trip/view with trip, members, overview, canEdit, tripBase, isDemo
     *   - post: the trip is on its second day for the reader, whatever day that is
     *   - calledBy: GET /demo/trip
     */
    @GetMapping
    public String showDemoTrip(HttpServletRequest request, Model model) {
        addOverview(request, model);
        return "trip/view";
    }

    /**
     * The demo trip's members: the sheet over the overview, as someone who may invite but
     * does not manage the others sees it. Making an invite link is answered with the
     * sign-in prompt, like every other change in the demo.
     *
     * @contract
     *   - post: htmx request: the sheet's content; otherwise trip/view with the sheet open
     *   - post: memberSheet has no link to manage anyone and no invite link
     *   - calledBy: GET /demo/trip/members
     */
    @GetMapping("/members")
    public String showDemoMembers(HttpServletRequest request, Model model) {
        TripResponse trip = demoDataProvider.on(viewerTime.today(request)).getDemoTrip();
        model.addAttribute("memberSheet", memberViewHelper.sheet(trip.getMembers(), trip.getOwnerId(), false, true,
                null, TRIP_BASE, viewerTime.zone(request)));
        model.addAttribute("sheetAddress", TRIP_BASE + "/members");
        model.addAttribute("sheetView", MemberWebController.LIST_FRAGMENT);
        model.addAttribute("sheetTitle", MemberWebController.LIST_TITLE);
        model.addAttribute("sheetCloseHref", TRIP_BASE);
        if ("true".equals(request.getHeader("HX-Request"))) {
            addDemoTrip(model, trip);
            return MemberWebController.LIST_FRAGMENT;
        }
        addOverview(request, model);
        return "trip/view";
    }

    private void addOverview(HttpServletRequest request, Model model) {
        LocalDateTime now = viewerTime.now(request);
        DemoDataProvider demo = demoDataProvider.on(now.toLocalDate());
        TripResponse trip = demo.getDemoTrip();
        addDemoTrip(model, trip);
        model.addAttribute("overview", tripOverviewViewHelper.build(new TripOverviewViewHelper.Input(
                trip, TRIP_BASE, now.toLocalDate(), now.toLocalTime(),
                demo.getAllDemoActivities(), demo.getDemoTodos(), demo.getDemoExpenses(), demo.getDemoDocuments(),
                demo.getDemoSettlement(), null)));
    }
}
