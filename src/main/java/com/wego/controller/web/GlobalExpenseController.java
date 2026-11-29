package com.wego.controller.web;

import com.wego.entity.User;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.GlobalExpenseService;
import com.wego.service.GlobalExpenseViewHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * The expense page across trips (/expenses): what the signed-in user can get back and has
 * to pay, trip by trip. Each trip leads to its own expense page; nothing is changed here.
 *
 * @contract
 *   - Requires authentication
 *   - calledBy: the global navigation
 *   - calls: GlobalExpenseService, GlobalExpenseViewHelper
 */
@Controller
@RequestMapping("/expenses")
@RequiredArgsConstructor
public class GlobalExpenseController extends BaseWebController {

    static final String VIEW = "expense/global-overview";

    private final GlobalExpenseService globalExpenseService;
    private final GlobalExpenseViewHelper viewHelper;

    /**
     * @contract
     *   - pre: user is authenticated; otherwise redirects to /login
     *   - post: model has ledger (GlobalExpenseViewHelper.Ledger)
     *   - calls: GlobalExpenseService#getTripSummaries, GlobalExpenseViewHelper#ledger
     *
     * @param principal The signed-in user
     * @param model The view model
     * @return The page, or the redirect to the sign-in page
     */
    @GetMapping
    public String showExpenseOverview(@CurrentUser UserPrincipal principal, Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        model.addAttribute("ledger", viewHelper.ledger(globalExpenseService.getTripSummaries(user.getId())));
        return VIEW;
    }
}
