package com.wego.controller.web;

import com.wego.config.FeatureFlags;
import com.wego.service.TripEventHub;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tells a trip page where to listen for other people's changes, and where the trip stood
 * when the page was made (fragments/head.html writes both into the page; js/lib/live.js
 * reads them).
 *
 * The position is read here, before the controller loads anything: a change made while
 * the page is being put together then shows as a difference when the page connects, and
 * the page fetches again. Read after the data, such a change could be missed.
 *
 * The hub is asked for, not required: a test of one controller (@WebMvcTest) has no hub,
 * and its pages simply do not listen.
 *
 * @contract
 *   - post: liveEvents and liveAt are in the model of a GET for a page under
 *           /trips/{tripId} when live updates are on; otherwise neither is
 *   - invariant: the sample trip (/demo/**) never listens: its address is not under /trips
 *   - invariant: a share link's reader never listens: everyone reading through one link is
 *                the same reader to the hub, which allows one reader only a few listeners
 */
@ControllerAdvice(basePackages = "com.wego.controller.web")
public class LiveUpdatesAdvice {

    private static final Pattern TRIP_PAGE = Pattern.compile("/trips/([0-9a-fA-F-]{36})(?:/.*)?");

    private final ObjectProvider<TripEventHub> hub;
    private final FeatureFlags featureFlags;

    public LiveUpdatesAdvice(ObjectProvider<TripEventHub> hub, FeatureFlags featureFlags) {
        this.hub = hub;
        this.featureFlags = featureFlags;
    }

    @ModelAttribute
    public void livePosition(HttpServletRequest request, Model model) {
        if (!featureFlags.isLiveUpdates() || !"GET".equals(request.getMethod()) || ShareViewAdvice.isShareViewer()) {
            return;
        }
        UUID tripId = tripOf(request);
        TripEventHub events = tripId == null ? null : hub.getIfAvailable();
        if (events == null) {
            return;
        }
        model.addAttribute("liveEvents", "/trips/" + tripId + "/events");
        model.addAttribute("liveAt", events.position(tripId));
    }

    /** The trip in the address of the page being handled (/trips/{id} and below), or null. */
    static UUID tripOf(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Matcher matcher = TRIP_PAGE.matcher(path);
        if (!matcher.matches()) {
            return null;
        }
        try {
            return UUID.fromString(matcher.group(1));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
