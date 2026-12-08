package com.wego.controller.web;

import com.wego.security.CurrentUser;
import com.wego.security.ShareAccess;
import com.wego.security.UserPrincipal;
import com.wego.service.ShareLinkService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Where a share link leads (ADR-011): straight to the trip, which can then be read without
 * signing in; or to a page that says the link no longer works.
 *
 * Opening a link signs nobody in. It notes in the session that this browser may read that
 * trip (ShareAccess); each request for the trip is then answered for the link's reader
 * (ShareViewerFilter), for as long as the link exists.
 *
 * @contract
 *   - pre: none: these addresses are open to everyone
 *   - calls: ShareLinkService#open
 */
@Controller
@RequiredArgsConstructor
@Slf4j
public class ShareController extends BaseWebController {

    static final String VIEW = "trip/share";

    private static final Pattern TOKEN_PATTERN = Pattern.compile("[A-Za-z0-9_-]+");
    private static final int MAX_TOKEN_LENGTH = 64;

    private final ShareLinkService shareLinkService;

    /** A session that reads a shared trip is kept as long as a signed-in one. */
    @Value("${wego.session.signed-in-timeout:7d}")
    private Duration keepFor;

    /**
     * Opens a share link.
     *
     * @contract
     *   - post: a link that works: this session may read the trip, and is sent to it. The
     *           token is not in the address of any page after this one
     *   - post: someone signed in who is a member of the trip already is sent to it as
     *           themselves; nothing is noted
     *   - post: anything else — not a token, a link that was taken back: the page that says
     *           the link no longer works; no session is started
     *   - calls: ShareLinkService#open, ShareAccess#grant
     *   - calledBy: GET /share/{token}
     */
    @GetMapping("/share/{token}")
    public String open(@PathVariable String token,
                       @CurrentUser UserPrincipal principal,
                       HttpServletRequest request) {
        if (!isValidTokenFormat(token)) {
            return VIEW;
        }
        UUID userId = principal != null && !principal.isShareViewer() ? principal.getId() : null;
        Optional<ShareLinkService.Opened> opened = shareLinkService.open(token, userId);
        if (opened.isEmpty()) {
            return VIEW;
        }
        UUID tripId = opened.get().tripId();
        if (!opened.get().member()) {
            HttpSession session = request.getSession(true);
            ShareAccess.grant(session, tripId, opened.get().linkId());
            int seconds = Math.toIntExact(keepFor.toSeconds());
            if (session.getMaxInactiveInterval() < seconds) {
                session.setMaxInactiveInterval(seconds);
            }
            log.info("Share link {} opened for trip {}", opened.get().linkId(), tripId);
        }
        return "redirect:/trips/" + tripId;
    }

    /**
     * The page that says a share link no longer works. A reader whose link was taken back
     * while they were reading is sent here (ShareViewerFilter).
     *
     * @contract
     *   - post: the page; nothing about any trip
     *   - calledBy: GET /share
     */
    @GetMapping("/share")
    public String ended() {
        return VIEW;
    }

    private static boolean isValidTokenFormat(String token) {
        return token != null
                && token.length() <= MAX_TOKEN_LENGTH
                && TOKEN_PATTERN.matcher(token).matches();
    }
}
