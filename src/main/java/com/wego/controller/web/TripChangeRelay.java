package com.wego.controller.web;

import com.wego.service.TripChanged;
import com.wego.service.TripEventHub;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Hands the changes the services announce to the hub, once they are committed, together
 * with the tab that made them (the X-WeGo-Tab header of the request being handled): that
 * tab has the result already and is not told.
 *
 * Here, in the web layer, because the services do not know about requests. Every write
 * goes through this — pages, forms without JavaScript, the REST API — because it listens
 * to the services, not to the controllers.
 *
 * @contract
 *   - invariant: a change that was rolled back is not passed on
 *   - invariant: never throws: failing to tell the others does not fail a write
 *   - calledBy: Spring, after the commit of the transaction a TripChanged was published in
 *               (at once when there was no transaction)
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TripChangeRelay {

    private final TripEventHub hub;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTripChanged(TripChanged change) {
        try {
            hub.publish(change, currentTab());
        } catch (RuntimeException e) {
            log.warn("A change of trip {} was not passed on: {}", change.tripId(), e.toString());
        }
    }

    /** The tab of the request this thread is handling, or null (no request, or no tab named). */
    private static String currentTab() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servlet)) {
            return null;
        }
        HttpServletRequest request = servlet.getRequest();
        return TripEventsController.tabOf(request.getHeader(TripEventsController.TAB_HEADER));
    }
}
