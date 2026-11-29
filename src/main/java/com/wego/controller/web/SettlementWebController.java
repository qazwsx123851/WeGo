package com.wego.controller.web;

import com.wego.dto.response.PaymentResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.SettlementService;
import com.wego.service.SettlementViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Settling a trip: who still pays whom, marking a payment as paid, taking that back.
 *
 * The page is expense/settlement.html; what changes on it is the fragment
 * {@code expense/fragments :: settle-board}. The sample trip's copy is
 * DemoSettlementController.
 *
 * @contract
 *   - invariant: every address needs a signed-in member of the trip; marking and taking
 *                back need the right to edit it (SettlementService checks)
 *   - invariant: an htmx request gets the fragment, any other request a redirect to the page
 *   - calls: SettlementService, SettlementViewHelper
 */
@Controller
@RequestMapping("/trips/{tripId}/settlement")
@RequiredArgsConstructor
@Slf4j
public class SettlementWebController extends BaseWebController {

    public static final String VIEW = "expense/settlement";
    public static final String BOARD_FRAGMENT = "expense/fragments :: settle-board";

    /** The payment on the card is not one the trip asks for any more. */
    static final String NOT_ASKED_ANY_MORE =
            "這一筆已經不在要付的清單裡：可能剛剛有人標過，或花費改過了。下面是現在的結果。";

    private final SettlementService settlementService;
    private final SettlementViewHelper settlementViewHelper;

    /**
     * The settling page.
     *
     * @contract
     *   - pre: the user is a member of the trip
     *   - post: the payments still to be made and the ones that were recorded
     *   - calls: SettlementService#calculateSettlement, #getPayments
     */
    @GetMapping
    public String showSettlement(@PathVariable UUID tripId,
                                 @CurrentUser UserPrincipal principal,
                                 HttpServletRequest request,
                                 Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        addBoard(trip, user, model);
        // An open page asking again (X-WeGo-Refresh): the board alone
        return isRefresh(request) ? BOARD_FRAGMENT : VIEW;
    }

    /**
     * Marks a payment as paid: records the payment the card shows.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: htmx → the board as it now is; otherwise a redirect to the page
     *   - post: when the trip no longer asks for that payment (it was marked a moment ago,
     *           or an expense changed since the page was loaded), nothing is recorded and
     *           the board says so
     *   - calls: SettlementService#recordPayment
     */
    @PostMapping("/settle")
    public String markPaid(@PathVariable UUID tripId,
                           @RequestParam UUID from,
                           @RequestParam UUID to,
                           @RequestParam BigDecimal amount,
                           @CurrentUser UserPrincipal principal,
                           HttpServletRequest request,
                           Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        boolean recorded = settlementService.recordPayment(tripId, from, to, amount, user.getId());
        return changed(trip, user, recorded ? null : NOT_ASKED_ANY_MORE, request, model);
    }

    /**
     * Takes a payment back: its record is deleted.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: htmx → the board as it now is; otherwise a redirect to the page
     *   - post: a payment that is already gone changes nothing, and is no error
     *   - calls: SettlementService#removePayment
     */
    @PostMapping("/unsettle")
    public String takeBack(@PathVariable UUID tripId,
                           @RequestParam UUID payment,
                           @CurrentUser UserPrincipal principal,
                           HttpServletRequest request,
                           Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        settlementService.removePayment(tripId, payment, user.getId());
        return changed(trip, user, null, request, model);
    }

    private String changed(TripResponse trip, User user, String problem, HttpServletRequest request, Model model) {
        String page = "/trips/" + trip.getId() + "/settlement";
        if (!isHtmx(request)) {
            return problem != null ? redirectWithError(page, problem) : "redirect:" + page;
        }
        addBoard(trip, user, model);
        model.addAttribute("settleProblem", problem);
        return BOARD_FRAGMENT;
    }

    private void addBoard(TripResponse trip, User user, Model model) {
        UUID tripId = trip.getId();
        String base = "/trips/" + tripId;
        SettlementResponse settlement;
        List<PaymentResponse> paid;
        try {
            settlement = settlementService.calculateSettlement(tripId, user.getId());
            paid = settlementService.getPayments(tripId, user.getId());
        } catch (ForbiddenException e) {
            throw e;
        } catch (RuntimeException e) {
            // The page still opens, and says that the figures could not be worked out
            log.error("Failed to work out the settlement of trip {}", tripId, e);
            settlement = null;
            paid = List.of();
            model.addAttribute("settleFailed", true);
        }
        model.addAttribute("trip", trip);
        model.addAttribute("board", settlementViewHelper.board(trip, settlement, paid, user.getId()));
        model.addAttribute("canEdit", canEdit(findCurrentMember(trip, user.getId())));
        model.addAttribute("tripBase", base);
        model.addAttribute("settleBase", base + "/settlement");
    }
}
