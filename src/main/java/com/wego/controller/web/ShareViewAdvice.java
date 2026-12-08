package com.wego.controller.web;

import com.wego.security.UserPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Tells every page whether its reader came through a share link (ADR-011): the layout then
 * says that the trip can only be read, and leaves out what such a reader has no use for —
 * the assistant, their own spending, leaving the trip.
 *
 * What the reader may do is not decided here (PermissionChecker, ShareViewerFilter); this
 * only keeps the page from offering what would be refused.
 *
 * @contract
 *   - post: the model attribute {@code shareView} is true for a request that runs as a
 *           share link's reader (ShareViewerPrincipal), false for every other
 */
@ControllerAdvice(basePackages = "com.wego.controller.web")
public class ShareViewAdvice {

    static final String ATTRIBUTE = "shareView";

    @ModelAttribute(ATTRIBUTE)
    public boolean shareView() {
        return isShareViewer();
    }

    /**
     * @contract
     *   - post: true when the request runs as a share link's reader
     */
    static boolean isShareViewer() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.getPrincipal() instanceof UserPrincipal principal
                && principal.isShareViewer();
    }
}
