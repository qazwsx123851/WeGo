package com.wego.controller.web;

import com.wego.service.DemoDataProvider;
import com.wego.service.TripListViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.security.Principal;
import java.time.LocalDate;

/**
 * Controller for the public landing page and the old address of the trip list.
 *
 * @contract
 *   - calledBy: Browser requests
 */
@Controller
@RequiredArgsConstructor
public class HomeController {

    private static final String SAMPLE_TRIP = "/demo/trip";

    private final DemoDataProvider demoDataProvider;
    private final TripListViewHelper tripListViewHelper;
    private final ViewerTime viewerTime;

    /**
     * The landing page: what the app is, the way in, and the sample trip.
     *
     * @contract
     *   - post: view index with sample (the sample trip as a boarding pass that leads to
     *           /demo/trip, as it is today for the reader) and signedIn
     *   - post: signedIn is true for someone who is signed in: the page then leads to
     *           their trips instead of to signing in
     */
    @GetMapping("/")
    public String home(HttpServletRequest request, Principal principal, Model model) {
        LocalDate today = viewerTime.today(request);
        model.addAttribute("sample",
                tripListViewHelper.card(demoDataProvider.on(today).getDemoTrip(), today, SAMPLE_TRIP));
        model.addAttribute("signedIn", principal != null);
        return "index";
    }

    /**
     * The dashboard was merged into the trip list (UI refactor 2.4.7). The address stays
     * for bookmarks and links in old messages.
     *
     * @contract
     *   - pre: User is authenticated via OAuth2 (enforced by SecurityConfig)
     *   - post: Redirects to /trips. Flash attributes do not survive this second
     *           redirect, so code inside the app redirects to /trips directly
     */
    @GetMapping("/dashboard")
    public String dashboard() {
        return "redirect:/trips";
    }
}
