package com.wego.controller.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.support.RequestContextUtils;

/**
 * Leaving for another page with a message for it.
 */
public final class Redirects {

    /** The view of an answer with nothing in it: the response's headers say what to do. */
    public static final String NOTHING = "fragments/ui/state :: nothing";

    private Redirects() {
    }

    /**
     * A page asks for the next one itself; a request sent by htmx is answered for a part
     * of the page, and a redirect there would be followed inside that request: the message
     * would be spent on an answer nobody sees. Such a request is told to go to the page
     * instead (HX-Redirect), and the message waits for it.
     *
     * @contract
     *   - pre: called while the request is being handled; response may be null
     *   - pre: target starts with "/"; message is written for the person
     *   - post: the flash attribute key is the message, for the next page
     *   - post: returns the redirect view name for target; for an htmx request, the view of
     *           an empty answer whose HX-Redirect header names target
     *
     * @param key "error" or "success": the layout shows either as a notification
     */
    public static String withFlash(HttpServletRequest request, HttpServletResponse response,
                                   String target, String key, String message) {
        RequestContextUtils.getOutputFlashMap(request).put(key, message);
        if (isHtmx(request) && response != null) {
            RequestContextUtils.saveOutputFlashMap(target, request, response);
            response.setHeader("HX-Redirect", target);
            return NOTHING;
        }
        return "redirect:" + target;
    }

    /**
     * @contract
     *   - post: true only when the HX-Request header is "true": htmx (or the page's own
     *           script) sent the request and expects a piece of the page
     */
    public static boolean isHtmx(HttpServletRequest request) {
        return "true".equals(request.getHeader("HX-Request"));
    }
}
