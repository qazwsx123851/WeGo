package com.wego.controller.web;

import com.wego.dto.response.TripResponse;
import com.wego.service.DemoDataProvider;
import com.wego.service.PersonalExpenseViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.LocalDate;

/**
 * What the sample trip's first member spent themselves, for visitors who are not signed in.
 *
 * The same template and view helper as {@link PersonalExpenseWebController}; only where
 * the figures come from differs. There is nothing to write to: the forms' addresses do not
 * exist here, and the page answers a tap on one with the sign-in prompt (js/lib/demo.js).
 *
 * @contract
 *   - pre: none (no sign-in)
 *   - calls: DemoDataProvider, PersonalExpenseViewHelper
 */
@Controller
@RequestMapping("/demo/trip/personal-expenses")
@RequiredArgsConstructor
public class DemoPersonalExpenseController extends DemoWebController {

    private final DemoDataProvider demoDataProvider;
    private final PersonalExpenseViewHelper personalExpenseViewHelper;
    private final ViewerTime viewerTime;

    /**
     * The sample trip's page of personal spending.
     *
     * @contract
     *   - post: the product's page, with every link inside the demo
     */
    @GetMapping
    public String showDemoPersonalExpenses(HttpServletRequest request, Model model) {
        LocalDate today = viewerTime.today(request);
        DemoDataProvider demo = demoDataProvider.on(today);
        TripResponse trip = demo.getDemoTrip();
        addDemoTrip(model, trip);
        model.addAttribute("board", personalExpenseViewHelper.board(trip, demo.getDemoPersonalExpenses(),
                demo.getDemoPersonalSummary(), TRIP_BASE, null, today));
        model.addAttribute("personalHref", TRIP_BASE + "/personal-expenses");
        model.addAttribute("personalBase", TRIP_BASE + "/personal-expenses");
        return PersonalExpenseWebController.VIEW;
    }
}
