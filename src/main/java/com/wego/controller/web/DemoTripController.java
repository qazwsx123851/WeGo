package com.wego.controller.web;

import com.wego.dto.response.TripResponse;
import com.wego.service.DemoDataProvider;
import com.wego.service.TripOverviewViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The overview of the demo trip (no sign-in needed).
 *
 * The same template and the same view model as {@link TripController#showTripDetail}; only
 * the trip comes from {@link DemoDataProvider}. The demo trip always began the day before,
 * so the overview shows a trip that is under way: the stop one would be at now, the next
 * one, what was spent today.
 *
 * @contract
 *   - pre: No authentication required
 *   - post: Renders trip/view with the demo trip
 *   - calls: DemoDataProvider, TripOverviewViewHelper, ViewerTime
 */
@Controller
@RequestMapping("/demo/trip")
@RequiredArgsConstructor
public class DemoTripController extends DemoWebController {

    private final DemoDataProvider demoDataProvider;
    private final TripOverviewViewHelper tripOverviewViewHelper;
    private final ViewerTime viewerTime;

    /**
     * @contract
     *   - post: returns trip/view with trip, members, overview, canEdit, tripBase, isDemo
     *   - post: the trip is on its second day for the reader, whatever day that is
     *   - calledBy: GET /demo/trip
     */
    @GetMapping
    public String showDemoTrip(HttpServletRequest request, Model model) {
        LocalDateTime now = viewerTime.now(request);
        DemoDataProvider demo = demoDataProvider.on(now.toLocalDate());
        TripResponse trip = demo.getDemoTrip();

        addDemoTrip(model, trip);
        // The demo has no documents yet (they come with the document page)
        model.addAttribute("overview", tripOverviewViewHelper.build(new TripOverviewViewHelper.Input(
                trip, TRIP_BASE, now.toLocalDate(), now.toLocalTime(),
                demo.getAllDemoActivities(), demo.getDemoTodos(), demo.getDemoExpenses(), List.of(),
                demo.getDemoSettlement(), null)));

        return "trip/view";
    }
}
