package com.wego.controller.web;

import com.wego.domain.trip.TripPhase;
import com.wego.dto.response.TripResponse;
import com.wego.service.ActivityService;
import com.wego.service.DocumentService;
import com.wego.service.ExpenseService;
import com.wego.service.SettlementService;
import com.wego.service.ShareLinkService;
import com.wego.service.StatisticsService;
import com.wego.service.TodoService;
import com.wego.service.TripOverviewViewHelper;
import com.wego.service.TripViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * What the trip's overview (templates/trip/view.html) shows, put into the view model.
 *
 * The overview is the page under more than one address: the trip itself, and the sheets
 * that open over it (the members, the trip's settings). Each of their controllers shows the
 * same page, so the model is built here once.
 *
 * @contract
 *   - calledBy: TripController, MemberWebController
 *   - calls: TripViewHelper#phaseOf, TripOverviewViewHelper#build and the services of what
 *            the trip's phase shows
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TripOverviewModel {

    private final ActivityService activityService;
    private final TodoService todoService;
    private final ExpenseService expenseService;
    private final DocumentService documentService;
    private final SettlementService settlementService;
    private final StatisticsService statisticsService;
    private final ShareLinkService shareLinkService;
    private final TripViewHelper tripViewHelper;
    private final TripOverviewViewHelper tripOverviewViewHelper;
    private final ViewerTime viewerTime;

    /**
     * Adds the overview of a trip for the person looking at it.
     *
     * @contract
     *   - pre: trip was loaded for userId, who is a member of it
     *   - post: model has trip, members, tripBase, canEdit, isOwner, tripShared and overview
     *   - post: tripShared says whether the trip can be read through a share link
     *   - post: only what the phase shows is loaded: stops and todos before the trip; stops,
     *           expenses and documents during it; the settlement and the totals after it
     *   - post: a part that cannot be loaded is left out and the page is still shown
     *
     * @param model The view model
     * @param trip The trip, with its members
     * @param userId Who is looking
     * @param canEdit Whether they may change the trip's content
     * @param isOwner Whether they own the trip
     * @param request The current request, for the viewer's time zone
     */
    public void fill(Model model, TripResponse trip, UUID userId, boolean canEdit, boolean isOwner,
                     HttpServletRequest request) {
        UUID id = trip.getId();
        String tripBase = "/trips/" + id;
        model.addAttribute("trip", trip);
        model.addAttribute("members", trip.getMembers());
        model.addAttribute("tripBase", tripBase);
        model.addAttribute("canEdit", canEdit);
        model.addAttribute("isOwner", isOwner);
        model.addAttribute("tripShared", Boolean.TRUE.equals(load("sharing", id, () -> shareLinkService.isShared(id, userId))));

        LocalDateTime now = viewerTime.now(request);
        TripPhase phase = tripViewHelper.phaseOf(trip, now.toLocalDate());
        boolean before = phase == TripPhase.BEFORE;
        boolean during = phase == TripPhase.DURING;
        boolean after = phase == TripPhase.AFTER;

        model.addAttribute("overview", tripOverviewViewHelper.build(new TripOverviewViewHelper.Input(
                trip, tripBase, now.toLocalDate(), now.toLocalTime(),
                after ? null : load("stops", id, () -> activityService.getActivitiesByTrip(id, userId)),
                before ? load("todos", id, () -> todoService.getTodosByTrip(id, userId)) : null,
                during ? load("expenses", id, () -> expenseService.getExpensesByTrip(id, userId)) : null,
                during ? load("documents", id, () -> documentService.getDocumentsByTrip(id, userId, false)) : null,
                after ? load("settlement", id, () -> settlementService.calculateSettlement(id, userId)) : null,
                after ? load("categories", id, () -> statisticsService.getCategoryBreakdown(id, userId)) : null)));
    }

    /**
     * Loads one part of the overview. The overview is a summary of other pages: when one
     * of them cannot be read the rest is still worth showing, and the page it belongs to
     * will say what is wrong.
     */
    private <T> T load(String what, UUID tripId, Supplier<T> source) {
        try {
            return source.get();
        } catch (RuntimeException e) {
            log.warn("Overview of trip {}: could not load {}: {}", tripId, what, e.getMessage());
            return null;
        }
    }
}
