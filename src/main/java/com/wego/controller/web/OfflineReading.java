package com.wego.controller.web;

import com.wego.config.FeatureFlags;
import com.wego.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Says which answers the reader's device may keep for reading without a connection
 * (ADR-009). The service worker keeps an answer only when it carries {@link #HEADER}; so
 * what is kept is decided here, where the page is known, not in the browser by guessing
 * from addresses.
 *
 * Kept: the pages of trips and the list of trips, and the parts of them that are fetched
 * on their own (another day, a stop's details). Not kept: a form (its token would be old
 * by the time it is sent), a page that shows a message meant to be seen once, anything
 * that is not a 200.
 *
 * The header's value names whose pages these are — a digest of the person's id, which
 * says nothing about them. The worker throws away what it kept when the name changes, so
 * one person never reads another's trips on a shared device.
 *
 * The same class tells the layout to register the worker (model attribute
 * {@code offlineWorker}), on every page a signed-in person sees.
 *
 * @contract
 *   - invariant: nothing is marked when the feature is off or nobody is signed in;
 *                a share link's reader counts as nobody
 *   - invariant: the header never contains the person's id itself
 *   - calledBy: Spring MVC, after a controller has chosen its view
 */
@Component
@RequiredArgsConstructor
public class OfflineReading implements HandlerInterceptor, WebMvcConfigurer {

    /** On an answer the device may keep; read by js/lib/offline-worker.js. */
    public static final String HEADER = "X-WeGo-Offline";

    /** The model attribute with the worker's address, for fragments/head.html. */
    static final String WORKER_ATTRIBUTE = "offlineWorker";
    static final String WORKER_ADDRESS = "/sw.js";

    private static final Pattern TRIP_PAGE = Pattern.compile("/trips(?:/[0-9a-fA-F-]{36}(?:/.*)?)?/?");
    /** The same addresses the page treats as leading to a form (js/lib/block-writes.js). */
    private static final Pattern FORM = Pattern.compile(".*/(?:new|create|edit|duplicate|upload|optimize)/?");

    private final FeatureFlags featureFlags;

    /**
     * Registers itself, for every address: what it does depends on the answer, not on
     * where the request went.
     *
     * @contract
     *   - post: this interceptor runs after every handler
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    /**
     * @contract
     *   - pre: called before the view is rendered (the response is not committed)
     *   - post: {@code offlineWorker} is in the model when the feature is on, someone is
     *           signed in and a view will be rendered
     *   - post: the response carries {@link #HEADER} only for a GET that is answered 200
     *           with a trip's page or the list of trips, that is not a form and shows no
     *           one-time message
     */
    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
                           ModelAndView modelAndView) {
        if (!featureFlags.isOffline() || modelAndView == null) {
            return;
        }
        String view = modelAndView.getViewName();
        if (view == null || view.startsWith("redirect:") || view.startsWith("forward:")) {
            return;
        }
        UUID userId = signedIn();
        if (userId == null) {
            return;
        }
        modelAndView.addObject(WORKER_ATTRIBUTE, WORKER_ADDRESS);

        if (!"GET".equals(request.getMethod()) || response.getStatus() != HttpStatus.OK.value()) {
            return;
        }
        if (!isKeepable(request.getRequestURI().substring(request.getContextPath().length()))) {
            return;
        }
        // A message shown once (a flash attribute): kept, it would be shown every time
        if (modelAndView.getModel().get("success") != null || modelAndView.getModel().get("error") != null) {
            return;
        }
        response.setHeader(HEADER, ownerOf(userId));
    }

    /**
     * @contract
     *   - post: true for /trips and for /trips/{id} and what is under it, except the
     *           addresses of forms
     */
    static boolean isKeepable(String path) {
        return TRIP_PAGE.matcher(path).matches() && !FORM.matcher(path).matches();
    }

    /**
     * @contract
     *   - pre: userId != null
     *   - post: the same 24 hexadecimal characters for the same person, every time; the
     *           id cannot be read from them
     */
    public static String ownerOf(UUID userId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(("wego-offline:" + userId).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }

    private static UUID signedIn() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof UserPrincipal principal)
                // A trip read through a share link is not kept: sharing can be stopped,
                // and what a device kept would go on being readable
                || principal.isShareViewer()) {
            return null;
        }
        return principal.getId();
    }
}
