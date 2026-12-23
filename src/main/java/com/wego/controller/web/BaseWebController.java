package com.wego.controller.web;

import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.security.UserPrincipal;
import com.wego.service.TripService;
import com.wego.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ui.Model;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

import java.util.UUID;

/**
 * Base controller providing common utilities for all Web controllers.
 *
 * Consolidates repeated patterns:
 * - getCurrentUser: resolves UserPrincipal to User entity (zero DB query)
 * - loadTrip: fetches a trip with error handling
 * - findCurrentMember: finds current user's membership in a trip
 * - canEdit/isOwner: permission checks from member summary
 * - isHtmx: tells a partial-update request from a page load
 * - isRefresh: tells an open page asking for its data again (live updates)
 * - redirectWithError/redirectWithSuccess/tripNotFound: a redirect that carries a message
 *   the next page shows
 * - openSheet/sheetDone: a form or a detail shown in the page's sheet, and closing it
 *   (docs/CONTRIB.md, 「抽屜有網址」)
 *
 * @contract
 *   - pre: UserService and TripService must be injected
 *   - post: Provides shared utility methods to subclasses
 */
@Slf4j
public abstract class BaseWebController {

    @Autowired
    protected UserService userService;

    /** Shown on the trip list when a trip cannot be opened. */
    public static final String TRIP_NOT_FOUND = "找不到這個行程，或你沒有權限查看。";

    /** Event the page listens for to close the sheet after a form in it was saved. */
    public static final String SHEET_DONE_EVENT = "wego:sheet-done";

    /** Event the page listens for to say what was done while the sheet stays open. */
    public static final String NOTICE_EVENT = "wego:notice";

    /** The view of an answer with nothing in it: the response's headers say what to do. */
    protected static final String NOTHING = "fragments/ui/state :: nothing";

    @Autowired
    protected TripService tripService;

    /**
     * Gets the current user from UserPrincipal (zero DB query).
     *
     * @param principal The authenticated user principal
     * @return The user entity or null if not authenticated
     */
    protected User getCurrentUser(UserPrincipal principal) {
        return principal == null ? null : principal.getUser();
    }

    /**
     * Loads a trip the person may see.
     *
     * @contract
     *   - post: null when there is no such trip or the person may not see it (the two are
     *           answered alike, so the answer does not tell which trips exist)
     *   - throws: anything else that went wrong goes on to the error page; a failure to
     *             read is not "no such trip"
     *
     * @param tripId The trip UUID
     * @param userId The requesting user's UUID
     * @return The trip response, or null if not found/forbidden
     */
    protected TripResponse loadTrip(UUID tripId, UUID userId) {
        try {
            return tripService.getTrip(tripId, userId);
        } catch (ResourceNotFoundException | ForbiddenException e) {
            log.warn("Trip {} cannot be opened by {}: {}", tripId, userId, e.getMessage());
            return null;
        }
    }

    /**
     * Finds the current member in the trip response.
     *
     * @param trip The trip response
     * @param userId The user ID
     * @return The member summary or null if not found
     */
    protected TripResponse.MemberSummary findCurrentMember(TripResponse trip, UUID userId) {
        if (trip == null || trip.getMembers() == null) {
            return null;
        }
        return trip.getMembers().stream()
                .filter(m -> m.getUserId().equals(userId))
                .findFirst()
                .orElse(null);
    }

    /**
     * Checks if the member has edit permission (OWNER or EDITOR).
     *
     * @param member The member summary
     * @return true if the member can edit
     */
    protected boolean canEdit(TripResponse.MemberSummary member) {
        return member != null &&
                (member.getRole() == Role.OWNER || member.getRole() == Role.EDITOR);
    }

    /**
     * Checks if the member is the trip owner.
     *
     * @param member The member summary
     * @return true if the member is OWNER
     */
    protected boolean isOwner(TripResponse.MemberSummary member) {
        return member != null && member.getRole() == Role.OWNER;
    }

    /**
     * Tells whether htmx (or the page's own script) sent the request and expects a piece
     * of the page, not a whole page.
     *
     * @contract
     *   - pre: request != null
     *   - post: true only when the HX-Request header is "true"
     *
     * @param request The current request
     * @return true for a partial-update request
     */
    protected static boolean isHtmx(HttpServletRequest request) {
        return "true".equals(request.getHeader("HX-Request"));
    }

    /** The header an open page sends to get the part of itself that shows the data. */
    public static final String REFRESH_HEADER = "X-WeGo-Refresh";

    /**
     * Tells whether an open page asks for its data again, because someone else changed it
     * (js/lib/live.js). The page's own address answers with the fragment it answers a save
     * with, so what the page keeps to itself (a filter, the day that is open) stays.
     *
     * A header of its own, not HX-Request: on the route page that one already means
     * "another day". Not a query parameter: the address would be remembered as the page
     * to come back to after signing in.
     *
     * @contract
     *   - pre: request != null
     *   - post: true only when the X-WeGo-Refresh header is present
     *   - invariant: the request is checked like the page it belongs to: someone who may
     *                not see the page gets the page's own refusal
     */
    protected static boolean isRefresh(HttpServletRequest request) {
        return request.getHeader(REFRESH_HEADER) != null;
    }

    /**
     * Redirects with a message for the person. The layout shows a flash `error` on the
     * next page as a notification; a query parameter would not be shown anywhere.
     *
     * @contract
     *   - pre: called while handling a request
     *   - pre: message is written for the person, with no technical detail
     *   - post: the flash attribute "error" is the message
     *   - post: returns the redirect view name for target; for an htmx request, the view of
     *           an empty answer whose HX-Redirect header names target
     *
     * @param target The path to redirect to, starting with "/"
     * @param message What happened and what to do next
     * @return The view name
     */
    protected String redirectWithError(String target, String message) {
        return redirectWithFlash(target, "error", message);
    }

    /**
     * Redirects with a message that says what was done. The layout shows a flash `success`
     * on the next page as a notification.
     *
     * @contract
     *   - pre: called while handling a request
     *   - post: the flash attribute "success" is the message
     *   - post: returns the redirect view name for target; for an htmx request, the view of
     *           an empty answer whose HX-Redirect header names target
     *
     * @param target The path to redirect to, starting with "/"
     * @param message What was done: 「已新增待辦」
     * @return The view name
     */
    protected String redirectWithSuccess(String target, String message) {
        return redirectWithFlash(target, "success", message);
    }

    /**
     * Leaves for another page with a message for it.
     *
     * A page asks for the next one itself; a request sent by htmx is answered for a part
     * of the page, and a redirect there would be followed inside that request: the message
     * would be spent on an answer nobody sees. Such a request is told to go to the page
     * instead (HX-Redirect), and the message waits for it.
     */
    private String redirectWithFlash(String target, String key, String message) {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
        HttpServletRequest request = attributes.getRequest();
        HttpServletResponse response = attributes.getResponse();
        RequestContextUtils.getOutputFlashMap(request).put(key, message);
        if (isHtmx(request) && response != null) {
            RequestContextUtils.saveOutputFlashMap(target, request, response);
            response.setHeader("HX-Redirect", target);
            return NOTHING;
        }
        return "redirect:" + target;
    }

    /**
     * The answer when the trip of the request cannot be opened: back to the trip list,
     * which says so.
     *
     * @contract
     *   - post: redirects to /trips with the flash error {@link #TRIP_NOT_FOUND}
     *
     * @return The view name
     */
    protected String tripNotFound() {
        return redirectWithError("/trips", TRIP_NOT_FOUND);
    }

    /**
     * Shows a fragment in the page's sheet when the page is rendered whole: the address of
     * a form or of a detail was opened directly, or a form came back with errors without
     * JavaScript. The layout renders the sheet already open.
     *
     * @contract
     *   - pre: view is a fragment selector written in code ("todo/fragments :: editor"),
     *          never taken from the request: the layout resolves it as a template
     *   - post: model has sheetView, sheetTitle and sheetCloseHref
     *
     * @param model The view model
     * @param view The fragment to show in the sheet
     * @param title The sheet's title: 「新增待辦」
     * @param closeHref Where closing the sheet leads: the page underneath
     */
    protected void openSheet(Model model, String view, String title, String closeHref) {
        model.addAttribute("sheetView", view);
        model.addAttribute("sheetTitle", title);
        model.addAttribute("sheetCloseHref", closeHref);
    }

    /**
     * Tells the page that what was open in the sheet has been saved: the sheet closes and
     * the message is shown as a notification. For the answer to an htmx request only.
     *
     * @contract
     *   - pre: the response is not committed
     *   - post: the response has the HX-Trigger header naming {@link #SHEET_DONE_EVENT}
     *           with the message; the header value is plain ASCII
     *
     * @param response The current response
     * @param message What was done: 「已新增待辦」
     */
    protected void sheetDone(HttpServletResponse response, String message) {
        response.setHeader("HX-Trigger", "{\"" + SHEET_DONE_EVENT + "\":{\"message\":\"" + jsonAscii(message) + "\"}}");
    }

    /**
     * Tells the page what was done when the sheet has more to show and stays open: the
     * message is shown as a notification. For the answer to an htmx request only.
     *
     * @contract
     *   - pre: the response is not committed
     *   - post: the response has the HX-Trigger header naming {@link #NOTICE_EVENT} with
     *           the message; the header value is plain ASCII
     *
     * @param response The current response
     * @param message What was done: 「已把美香改成檢視者」
     */
    protected void notice(HttpServletResponse response, String message) {
        response.setHeader("HX-Trigger", "{\"" + NOTICE_EVENT + "\":{\"message\":\"" + jsonAscii(message) + "\"}}");
    }

    /**
     * Writes text as the inside of a JSON string using ASCII only, so it can travel in a
     * response header.
     *
     * @contract
     *   - pre: text != null
     *   - post: every character outside printable ASCII, and the quote and backslash, is
     *           written as a JSON unicode escape (backslash, u, four hex digits)
     */
    static String jsonAscii(String text) {
        StringBuilder out = new StringBuilder(text.length() * 2);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x20 && c < 0x7f && c != '"' && c != '\\') {
                out.append(c);
            } else {
                out.append(String.format("\\u%04x", (int) c));
            }
        }
        return out.toString();
    }
}
