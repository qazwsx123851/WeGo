package com.wego.controller.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Controller for the public landing page and the old address of the trip list.
 *
 * @contract
 *   - calledBy: Browser requests
 */
@Controller
public class HomeController {

    /**
     * Landing page for unauthenticated users.
     *
     * @contract
     *   - post: Returns landing page view
     */
    @GetMapping("/")
    public String home() {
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
