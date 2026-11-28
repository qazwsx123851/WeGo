package com.wego.security;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.RequestPath;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.util.ArrayList;
import java.util.List;

/**
 * Which addresses have a controller behind them.
 *
 * Built once, from the path patterns of every controller mapping, and then
 * only compared against: asking the handler mappings themselves
 * ({@code getHandler}) would run interceptors' setup and leave attributes on
 * the request.
 *
 * Only the path is compared, not the method or the parameters: this answers
 * "could there be a page here", nothing finer.
 *
 * @contract
 *   - post: matches(request) is true when the request's path fits any controller pattern
 *   - post: when the patterns cannot be read, everything counts as known
 *           (the caller then does what it did before this class existed)
 *   - calledBy: UnknownPageEntryPoint (created by SecurityConfig, not a bean of its own,
 *     so that test slices importing SecurityConfig need nothing extra)
 */
@Slf4j
public class KnownPages {

    private final ApplicationContext context;
    private volatile List<PathPattern> patterns;

    public KnownPages(ApplicationContext context) {
        this.context = context;
    }

    /**
     * @contract
     *   - pre: request != null
     *   - post: true when a controller mapping's path pattern fits the request's path
     */
    public boolean matches(HttpServletRequest request) {
        List<PathPattern> known = patterns();
        if (known == null) {
            return true;
        }
        PathContainer path = RequestPath.parse(request.getRequestURI(), request.getContextPath())
                .pathWithinApplication();
        for (PathPattern pattern : known) {
            if (pattern.matches(path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The patterns, read on first use: the handler mappings are not ready
     * while the security configuration that needs this bean is being built.
     */
    private List<PathPattern> patterns() {
        List<PathPattern> known = patterns;
        if (known != null) {
            return known;
        }
        try {
            List<PathPattern> collected = new ArrayList<>();
            for (RequestMappingInfoHandlerMapping mapping
                    : context.getBeansOfType(RequestMappingInfoHandlerMapping.class).values()) {
                for (RequestMappingInfo info : mapping.getHandlerMethods().keySet()) {
                    for (String value : info.getPatternValues()) {
                        collected.add(PathPatternParser.defaultInstance.parse(value.isEmpty() ? "/" : value));
                    }
                }
            }
            known = List.copyOf(collected);
            patterns = known;
            log.debug("Known pages: {} path patterns", known.size());
            return known;
        } catch (RuntimeException e) {
            log.warn("Could not read the controller mappings; every address counts as known", e);
            return null;
        }
    }
}
