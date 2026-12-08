package com.wego.controller.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.security.Principal;

/**
 * Controller for the public landing page and the old address of the trip list.
 *
 * @contract
 *   - calledBy: Browser requests
 */
@Controller
public class HomeController {

    /**
     * The landing page: what the app is, the ways in (signing in, the sample trip), and
     * the film of what a trip holds. Nothing on it depends on the day or on any trip.
     *
     * @contract
     *   - post: view index with signedIn
     *   - post: signedIn is true for someone who is signed in: the page then leads to
     *           their trips instead of to signing in
     */
    @GetMapping("/")
    public String home(Principal principal, Model model) {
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
