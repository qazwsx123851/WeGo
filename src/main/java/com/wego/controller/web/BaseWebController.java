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
 * - openTrip/openTripToEdit: the person and the trip of the request, or the refusal
 * - redirectWithError/redirectWithSuccess: a redirect that carries a message
 *   the next page shows
 * - openSheet/closeSheet: a form or a detail shown in the page's sheet, and closing it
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

    /** Told to someone who may look at a trip and tried to change it. */
    public static final String VIEW_ONLY = "你在這個行程只能檢視，不能修改。";

    /** Event the page listens for to close the sheet after a form in it was saved. */
    public static final String SHEET_DONE_EVENT = "wego:sheet-done";

    /** Event the page listens for to say what was done while the sheet stays open. */
    public static final String NOTICE_EVENT = "wego:notice";

    /** The view of an answer with nothing in it: the response's headers say what to do. */
    protected static final String NOTHING = Redirects.NOTHING;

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
     * The person asking and the trip they asked for.
     *
     * @param user the signed-in person, or whoever reads through a share link
     * @param trip the trip, as that person may see it
     */
    protected record OpenTrip(User user, TripResponse trip) {

        public UUID userId() {
            return user.getId();
        }

        public UUID tripId() {
            return trip.getId();
        }

        /** Where the pages of the trip start. Templates build every link and form action from it. */
        public String base() {
            return tripBase(trip.getId());
        }

        /**
         * @contract
         *   - post: the person's place among the trip's members; null for someone who is
         *           not one (a share link's reader)
         */
        public TripResponse.MemberSummary me() {
            if (trip.getMembers() == null) {
                return null;
            }
            return trip.getMembers().stream()
                    .filter(member -> member.getUserId().equals(user.getId()))
                    .findFirst()
                    .orElse(null);
        }

        /** True for the trip's owner and its editors. */
        public boolean canEdit() {
            TripResponse.MemberSummary me = me();
            return me != null && me.getRole() != null && me.getRole().canEdit();
        }

        /** True for the trip's owner only. */
        public boolean isOwner() {
            TripResponse.MemberSummary me = me();
            return me != null && me.getRole() == Role.OWNER;
        }
    }

    /** Where the pages of a trip start. */
    protected static String tripBase(UUID tripId) {
        return "/trips/" + tripId;
    }

    /**
     * The person behind the request.
     *
     * @contract
     *   - post: never null
     *   - throws: SignInNeededException when nobody is signed in (answered with a redirect
     *             to the sign-in page)
     */
    protected User signedIn(UserPrincipal principal) {
        User user = getCurrentUser(principal);
        if (user == null) {
            throw new SignInNeededException();
        }
        return user;
    }

    /**
     * Opens the trip of the request for the person asking. Every page of a trip starts
     * here.
     *
     * @contract
     *   - post: the person and the trip, neither null
     *   - throws: SignInNeededException when nobody is signed in
     *   - throws: TripUnavailableException when there is no such trip or the person may
     *             not see it (answered by sending them to the trip list, which says so)
     */
    protected OpenTrip openTrip(UUID tripId, UserPrincipal principal) {
        User user = signedIn(principal);
        return new OpenTrip(user, loadTrip(tripId, user.getId()));
    }

    /**
     * Opens the trip for someone who is about to change it.
     *
     * @contract
     *   - pre: page is where this part of the trip is listed, from the trip's base: "/todos"
     *   - post: as {@link #openTrip}, and the person is the trip's owner or one of its editors
     *   - throws: SentBackException otherwise: back to that page, told that they may only
     *             look ({@link #VIEW_ONLY})
     */
    protected OpenTrip openTripToEdit(UUID tripId, UserPrincipal principal, String page) {
        OpenTrip open = openTrip(tripId, principal);
        if (!open.canEdit()) {
            throw new SentBackException(open.base() + page, VIEW_ONLY);
        }
        return open;
    }

    /**
     * Loads a trip the person may see.
     *
     * @contract
     *   - post: the trip, never null
     *   - throws: TripUnavailableException when there is no such trip or the person may not
     *             see it (the two are answered alike, so the answer does not tell which
     *             trips exist)
     *   - throws: anything else that went wrong goes on to the error page; a failure to
     *             read is not "no such trip"
     *
     * @param tripId The trip UUID
     * @param userId The requesting user's UUID
     * @return The trip response
     */
    protected TripResponse loadTrip(UUID tripId, UUID userId) {
        TripResponse trip;
        try {
            trip = tripService.getTrip(tripId, userId);
        } catch (ResourceNotFoundException | ForbiddenException e) {
            log.warn("Trip {} cannot be opened by {}: {}", tripId, userId, e.getMessage());
            throw new TripUnavailableException(tripId);
        }
        if (trip == null) {
            throw new TripUnavailableException(tripId);
        }
        return trip;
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
        return member != null && member.getRole() != null && member.getRole().canEdit();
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
        return Redirects.isHtmx(request);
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

    private String redirectWithFlash(String target, String key, String message) {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
        return Redirects.withFlash(attributes.getRequest(), attributes.getResponse(), target, key, message);
    }

    /**
     * What is shown in the page's sheet: a form, a detail, a question.
     *
     * @param view the fragment in the sheet
     */
    protected record Sheet(String view) {

        /**
         * The answer to a request for what is in the sheet.
         *
         * @contract
         *   - post: htmx request (the page is there already and the sheet asks for its
         *           content): the fragment alone; page is not run
         *   - post: any other request (the address was opened directly, or a form came
         *           back with errors without JavaScript): page has filled the model for
         *           the page underneath, and the answer is pageView, which the layout
         *           renders with the sheet already open
         *
         * @param pageView the page the sheet lies over
         * @param request the current request
         * @param page fills the model with what the page underneath shows
         */
        public String over(String pageView, HttpServletRequest request, Runnable page) {
            if (isHtmx(request)) {
                return view;
            }
            page.run();
            return pageView;
        }
    }

    /**
     * Puts a fragment in the page's sheet.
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
     * @return the sheet, to answer with: {@code openSheet(…).over(LIST_VIEW, request, …)}
     */
    protected Sheet openSheet(Model model, String view, String title, String closeHref) {
        model.addAttribute("sheetView", view);
        model.addAttribute("sheetTitle", title);
        model.addAttribute("sheetCloseHref", closeHref);
        return new Sheet(view);
    }

    /**
     * The answer to an htmx request whose form in the sheet was saved: the part of the page
     * that changed takes the place of the old one, the sheet closes and the message is
     * shown as a notification.
     *
     * @contract
     *   - pre: the response is not committed; the model has what fragment shows
     *   - post: the response retargets the swap to target (HX-Retarget, HX-Reswap outerHTML)
     *           and has the HX-Trigger header naming {@link #SHEET_DONE_EVENT} with the
     *           message; the header value is plain ASCII
     *
     * @param response The current response
     * @param message What was done: 「已新增待辦」
     * @param target The CSS selector of the part of the page to replace: "#todo-list"
     * @param fragment The fragment that replaces it
     * @return fragment
     */
    protected String closeSheet(HttpServletResponse response, String message, String target, String fragment) {
        response.setHeader("HX-Retarget", target);
        response.setHeader("HX-Reswap", "outerHTML");
        response.setHeader("HX-Trigger", "{\"" + SHEET_DONE_EVENT + "\":{\"message\":\"" + jsonAscii(message) + "\"}}");
        return fragment;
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
