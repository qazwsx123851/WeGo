package com.wego.controller.web;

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

    /** A payment that the settlement works out from several expenses, with nothing directly between the two people. */
    static final String NOTHING_MARKED =
            "這一筆是好幾筆花費合起來算出來的，兩個人之間沒有直接的帳，沒辦法單獨標成已付。";

    /** A payment that carried someone else's debt as well: only what the two owe each other directly was marked. */
    static final String WORKED_OUT_AGAIN =
            "兩個人之間直接的帳已經標成付清。這一筆還包含替其他人轉付的部分，所以剩下要付的重新算過了。";

    private final SettlementService settlementService;
    private final SettlementViewHelper settlementViewHelper;

    /**
     * The settling page.
     *
     * @contract
     *   - pre: the user is a member of the trip
     *   - post: the payments still to be made and the ones marked as paid
     *   - calls: SettlementService#calculateSettlement, #getPaidBetweenMembers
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
     * Marks a payment as paid: every open share the two people have in each other's
     * expenses is settled.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: htmx → the board as it now is; otherwise a redirect to the page
     *   - post: when nothing between the two people could be marked (the payment only
     *           exists because several debts were combined), the board says so
     *   - post: when what is left is not simply the list without this payment (the payment
     *           also carried someone else's debt), the board says that it was worked out again
     *   - calls: SettlementService#settleAllBetweenUsers
     */
    @PostMapping("/settle")
    public String markPaid(@PathVariable UUID tripId,
                           @RequestParam UUID from,
                           @RequestParam UUID to,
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
        List<String> before = payments(settlementService.calculateSettlement(tripId, user.getId()));
        settlementService.settleAllBetweenUsers(tripId, from, to, user.getId());
        List<String> after = payments(settlementService.calculateSettlement(tripId, user.getId()));

        String problem = null;
        if (after.equals(before)) {
            log.info("Nothing to settle directly between {} and {} in trip {}", from, to, tripId);
            problem = NOTHING_MARKED;
        } else {
            List<String> expected = before.stream().filter(pay -> !pay.startsWith(from + ">" + to + ":")).toList();
            if (!after.equals(expected)) {
                problem = WORKED_OUT_AGAIN;
            }
        }
        return changed(trip, user, problem, request, model);
    }

    /** The payments a settlement asks for, each as 「from>to:amount」, so two settlements can be compared. */
    private static List<String> payments(SettlementResponse settlement) {
        if (settlement == null || settlement.getSettlements() == null) {
            return List.of();
        }
        return settlement.getSettlements().stream()
                .map(pay -> pay.getFromUserId() + ">" + pay.getToUserId() + ":"
                        + (pay.getAmount() != null ? pay.getAmount().stripTrailingZeros().toPlainString() : ""))
                .sorted()
                .toList();
    }

    /**
     * Takes a payment back: the shares the two people settled for each other are open again.
     *
     * @contract
     *   - pre: the user may edit the trip
     *   - post: htmx → the board as it now is; otherwise a redirect to the page
     *   - calls: SettlementService#unsettleAllBetweenUsers
     */
    @PostMapping("/unsettle")
    public String takeBack(@PathVariable UUID tripId,
                           @RequestParam UUID from,
                           @RequestParam UUID to,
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
        settlementService.unsettleAllBetweenUsers(tripId, from, to, user.getId());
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
        List<SettlementResponse.SettlementItemResponse> paid;
        try {
            settlement = settlementService.calculateSettlement(tripId, user.getId());
            paid = settlementService.getPaidBetweenMembers(tripId, user.getId());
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
