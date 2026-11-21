package com.wego.controller.web;

import com.wego.dto.response.TripResponse;
import org.springframework.ui.Model;

/**
 * Base of the demo trip's controllers.
 *
 * A demo page is the product's own template filled with sample data. What makes it the demo
 * is set here, the same way on every page: where its links lead and what the visitor may do.
 * Nothing under /demo/** is ever written (DemoWriteFilter), so the page shows the same
 * entries an editor sees and answers them with the sign-in prompt
 * (src/main/frontend/src/js/lib/demo.js).
 *
 * @contract
 *   - calledBy: the Demo*Controller classes that return the product's templates
 */
public abstract class DemoWebController {

    /** Where the demo trip's pages start; the product's pages start at /trips/{id}. */
    public static final String TRIP_BASE = "/demo/trip";

    /**
     * Adds what every page of the demo trip needs.
     *
     * @contract
     *   - pre: trip is the demo trip
     *   - post: model has trip, members, tripBase = {@link #TRIP_BASE}, isDemo = true
     *   - post: canEdit = true, so the page shows what an editor sees; isOwner = false, so
     *           nothing that manages the trip or its members is offered
     *
     * @param model The view model
     * @param trip The demo trip
     */
    protected void addDemoTrip(Model model, TripResponse trip) {
        model.addAttribute("trip", trip);
        model.addAttribute("members", trip.getMembers());
        model.addAttribute("tripBase", TRIP_BASE);
        model.addAttribute("isDemo", true);
        model.addAttribute("canEdit", true);
        model.addAttribute("isOwner", false);
    }
}
