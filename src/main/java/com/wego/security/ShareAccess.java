package com.wego.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Which trips this browser may read through a share link: kept in the session, written
 * when a share link is opened (ShareController) and read on every request for a trip
 * (ShareViewerFilter).
 *
 * What is kept is only "this link was opened here". Whether the link still works is asked
 * each time (PermissionChecker#isShareViewer), so sharing that was stopped ends at once.
 *
 * @contract
 *   - invariant: reading never starts a session
 *   - invariant: at most MAX_TRIPS trips are kept; opening one more forgets the oldest
 */
public final class ShareAccess {

    static final String ATTRIBUTE = "wego.shared-trips";

    /** More than anyone reads at a time; a bound, so a session cannot be made to grow. */
    static final int MAX_TRIPS = 20;

    private ShareAccess() {
    }

    /**
     * Remembers that a share link was opened in this session.
     *
     * @contract
     *   - pre: session, tripId, linkId are not null
     *   - post: linkFor(…, tripId) is linkId for requests of this session
     */
    public static void grant(HttpSession session, UUID tripId, UUID linkId) {
        Map<UUID, UUID> next = new LinkedHashMap<>(read(session));
        next.remove(tripId);
        while (next.size() >= MAX_TRIPS) {
            next.remove(next.keySet().iterator().next());
        }
        next.put(tripId, linkId);
        // A new map each time: the one in the session is never changed while a request reads it
        session.setAttribute(ATTRIBUTE, Collections.unmodifiableMap(next));
    }

    /**
     * The share link this session opened for a trip.
     *
     * @contract
     *   - pre: request != null, tripId != null
     *   - post: the link's id, or null when none was opened (or there is no session)
     */
    public static UUID linkFor(HttpServletRequest request, UUID tripId) {
        HttpSession session = request.getSession(false);
        return session == null ? null : read(session).get(tripId);
    }

    /**
     * Forgets a trip: its link no longer works.
     *
     * @contract
     *   - post: linkFor(…, tripId) is null for requests of this session
     */
    public static void drop(HttpServletRequest request, UUID tripId) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return;
        }
        Map<UUID, UUID> next = new LinkedHashMap<>(read(session));
        if (next.remove(tripId) != null) {
            session.setAttribute(ATTRIBUTE, Collections.unmodifiableMap(next));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, UUID> read(HttpSession session) {
        try {
            Object kept = session.getAttribute(ATTRIBUTE);
            return kept instanceof Map<?, ?> map ? (Map<UUID, UUID>) map : Map.of();
        } catch (IllegalStateException e) {
            // The session ended between the request finding it and reading it
            return Map.of();
        }
    }
}
