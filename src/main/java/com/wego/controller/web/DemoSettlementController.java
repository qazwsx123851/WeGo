package com.wego.controller.web;

import com.wego.dto.response.TripResponse;
import com.wego.service.DemoDataProvider;
import com.wego.service.SettlementViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;
import java.util.UUID;

/**
 * Settling the sample trip, for visitors who are not signed in.
 *
 * The same template and view helper as {@link SettlementWebController}. Nothing can be
 * marked as paid: the page answers a tap on a button with the sign-in prompt
 * (js/lib/demo.js), and a request that gets through anyway is stopped by
 * DemoWriteInterceptor.
 *
 * @contract
 *   - pre: none (no sign-in)
 *   - post: what the page says about "you" is about the sample trip's first member
 *   - calls: DemoDataProvider, SettlementViewHelper
 */
@Controller
@RequestMapping("/demo/trip/settlement")
@RequiredArgsConstructor
public class DemoSettlementController extends DemoWebController {

    private final DemoDataProvider demoDataProvider;
    private final SettlementViewHelper settlementViewHelper;
    private final ViewerTime viewerTime;

    /**
     * The sample trip's settling page.
     *
     * @contract
     *   - post: the payments the sample trip still needs; nothing is marked as paid
     */
    @GetMapping
    public String showDemoSettlement(HttpServletRequest request, Model model) {
        DemoDataProvider demo = demoDataProvider.on(viewerTime.today(request));
        TripResponse trip = demo.getDemoTrip();
        UUID viewer = trip.getMembers() != null && !trip.getMembers().isEmpty()
                ? trip.getMembers().get(0).getUserId() : null;
        addDemoTrip(model, trip);
        model.addAttribute("board", settlementViewHelper.board(trip, demo.getDemoSettlement(), List.of(), viewer));
        model.addAttribute("settleBase", TRIP_BASE + "/settlement");
        return SettlementWebController.VIEW;
    }
}
