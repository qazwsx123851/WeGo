package com.wego.controller.web;

import com.wego.config.FeatureFlags;
import com.wego.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The two addresses that reading without a connection needs outside a trip's pages
 * (ADR-009).
 *
 * /sw.js is the service worker. It is served from the root so that it covers the whole
 * site (a worker only sees requests under the folder it was served from), and through a
 * controller so that the feature can be turned off: the same address then serves a worker
 * that throws away everything kept on the device and removes itself. A browser asks for
 * /sw.js again whenever a page of the site is opened, so the switch reaches every device
 * the next time it is used with a connection — which is why the address is open to
 * everyone: someone whose session has ended must get it too.
 *
 * /offline is the page the worker shows for an address that was never kept on the device.
 * It is fetched once, with a connection, and says nothing about anyone.
 *
 * @contract
 *   - invariant: neither address reads the session or anything about the reader
 *   - calledBy: js/lib/offline.js (registration), the browser (update checks),
 *               js/lib/offline-worker.js (the fallback page)
 */
@Controller
@RequiredArgsConstructor
public class ServiceWorkerController {

    static final String WORKER = "static/js/dist/sw.js";
    static final String REMOVER = "static/js/dist/sw-off.js";
    static final String FALLBACK_VIEW = "offline";

    private static final MediaType JAVASCRIPT = MediaType.parseMediaType("text/javascript;charset=UTF-8");

    private final FeatureFlags featureFlags;

    /**
     * @contract
     *   - post: 200, JavaScript: the worker when reading without a connection is turned
     *           on, the one that removes it when it is off
     *   - post: never stored by the browser's HTTP cache, so a new release or the switch
     *           is seen at the next page
     *   - calledBy: GET /sw.js
     */
    @GetMapping("/sw.js")
    public ResponseEntity<Resource> worker() {
        Resource script = new ClassPathResource(featureFlags.isOffline() ? WORKER : REMOVER);
        return ResponseEntity.ok()
            .contentType(JAVASCRIPT)
            .cacheControl(CacheControl.noCache())
            .body(script);
    }

    /**
     * @contract
     *   - post: the page that says "this was not kept on this device"
     *   - throws: ResourceNotFoundException (the 404 page) when the feature is turned off
     *   - calledBy: GET /offline (the service worker, to keep it for later)
     */
    @GetMapping("/offline")
    public String fallback() {
        if (!featureFlags.isOffline()) {
            throw new ResourceNotFoundException("Page", "offline");
        }
        return FALLBACK_VIEW;
    }
}
