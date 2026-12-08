package com.wego.controller.web;

import com.wego.config.FeatureFlags;
import com.wego.domain.permission.PermissionChecker;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.TripEventHub;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/**
 * Where an open trip page listens for other people's changes (ADR-008): a response that
 * stays open and is written to whenever something in the trip changes (EmitterListener
 * says what is written).
 *
 * Answers that end the listening for good are plain statuses with no body: a browser's
 * EventSource stops trying after any of them, and none of them touches the session (a
 * page's "trip not found" redirect would leave a message there for the next page).
 *
 * @contract
 *   - invariant: nothing is written about a trip to someone who may not see it
 *   - calledBy: js/lib/live.js (EventSource)
 */
@Controller
@RequiredArgsConstructor
@Slf4j
public class TripEventsController {

    /** The header a page's own requests carry, and the name of the same value here. */
    public static final String TAB_HEADER = "X-WeGo-Tab";

    /**
     * How long a connection lasts before the server ends it and the browser connects
     * again: long enough to be rare, short enough that someone who was taken off the trip
     * stops hearing about it.
     */
    static final long CONNECTION_MILLIS = 10 * 60 * 1000L;

    /** The wait before connecting again, spread out so that a restart is not followed by everyone at once. */
    static final long RETRY_MIN_MILLIS = 3000;
    static final long RETRY_SPREAD_MILLIS = 4000;

    private static final Pattern TAB = Pattern.compile("[A-Za-z0-9_-]{8,64}");

    private final TripEventHub hub;
    private final PermissionChecker permissionChecker;
    private final FeatureFlags featureFlags;

    /**
     * @contract
     *   - post: 404 when live updates are turned off, or the reader may not see the trip
     *           (which includes a trip that does not exist), or reads it through a share link
     *   - post: 204 when the reader already has as many pages listening as one person may
     *           (TripEventHub.LISTENERS_PER_USER): the browser does not try again
     *   - post: otherwise 200, text/event-stream: the trip's position at once, then its
     *           changes; ended by the server after CONNECTION_MILLIS
     *   - post: the session is not written to
     *   - calls: PermissionChecker#canView, TripEventHub#subscribe
     *   - calledBy: GET /trips/{tripId}/events?tab=…
     */
    @GetMapping(value = "/trips/{tripId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> events(@PathVariable UUID tripId,
                                             @RequestParam(required = false) String tab,
                                             @CurrentUser UserPrincipal principal) {
        if (!featureFlags.isLiveUpdates() || principal == null || principal.getUser() == null
                || principal.isShareViewer()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        UUID userId = principal.getUser().getId();
        if (!permissionChecker.canView(tripId, userId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }

        SseEmitter emitter = new SseEmitter(CONNECTION_MILLIS);
        EmitterListener listener = new EmitterListener(emitter);
        Optional<TripEventHub.Subscription> subscription = hub.subscribe(tripId, userId, tabOf(tab), listener);
        if (subscription.isEmpty()) {
            log.debug("User {} has too many pages listening; one more was refused", userId);
            return ResponseEntity.noContent().build();
        }
        listener.whenOver(() -> hub.unsubscribe(subscription.get()));
        // Subscribed first, greeted second: a change in between is sent as well as being
        // in the position, never lost
        listener.greet(hub.position(tripId), retryMillis());

        return ResponseEntity.ok()
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            // For proxies that hold a response back until it is complete (nginx)
            .header("X-Accel-Buffering", "no")
            .body(emitter);
    }

    /**
     * @contract
     *   - post: the value when it looks like a tab's name (js/lib/live.js makes them), else null
     */
    static String tabOf(String value) {
        return value != null && TAB.matcher(value).matches() ? value : null;
    }

    private static long retryMillis() {
        return RETRY_MIN_MILLIS + ThreadLocalRandom.current().nextLong(RETRY_SPREAD_MILLIS);
    }
}
