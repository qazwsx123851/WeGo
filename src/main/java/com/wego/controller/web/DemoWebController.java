package com.wego.controller.web;

import com.wego.dto.response.TripResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;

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

    /**
     * An address of the demo whose id is not an id: the product's addresses for adding
     * (…/activities/new, …/expenses/create, …/documents/new) have no page here, and their
     * last part lands where an id is expected. There is nothing at such an address, so it
     * is answered like any other address that does not exist, not as a malformed request.
     *
     * @contract
     *   - post: 404 with the error page
     *   - calledBy: Spring, for a path variable of a Demo*Controller that cannot be converted
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ModelAndView noSuchDemoPage(HttpServletRequest request) {
        ModelAndView page = new ModelAndView("error/error");
        page.addObject("errorPage", ErrorPage.of(HttpStatus.NOT_FOUND.value(), request.getMethod(), request.getRequestURI()));
        page.setStatus(HttpStatus.NOT_FOUND);
        return page;
    }
}
