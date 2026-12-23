package com.wego.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.wego.exception.RateLimitedException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Lets each client address ask the API only so many times a minute.
 *
 * @contract
 *   - pre: requestsPerMinute > 0
 *   - post: within the limit the request goes on unchanged
 *   - post: beyond it: 429, a JSON body with errorCode RATE_LIMITED, and no controller runs
 *   - invariant: at most 100,000 addresses are remembered, each for 5 minutes after it
 *                was last seen
 */
@Slf4j
public class ApiRateLimitFilter implements Filter {

    /** Maximum number of IP addresses to track (prevents memory exhaustion). */
    private static final int MAX_CACHE_SIZE = 100_000;

    /** TTL for bucket entries (5 minutes after last access). */
    private static final int CACHE_TTL_MINUTES = 5;

    private final int requestsPerMinute;

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(MAX_CACHE_SIZE)
            .expireAfterAccess(CACHE_TTL_MINUTES, TimeUnit.MINUTES)
            .build();

    public ApiRateLimitFilter(int requestsPerMinute) {
        if (requestsPerMinute <= 0) {
            throw new IllegalArgumentException("wego.rate-limit.requests-per-minute must be positive");
        }
        this.requestsPerMinute = requestsPerMinute;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String clientIp = getClientIP(httpRequest);
        if (buckets.get(clientIp, ip -> newBucket()).tryConsume(1)) {
            chain.doFilter(request, response);
            return;
        }
        log.warn("Rate limit exceeded for IP: {}", clientIp);
        httpResponse.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        httpResponse.setContentType("application/json");
        httpResponse.getWriter().write(
                "{\"success\":false,\"errorCode\":\"" + RateLimitedException.CODE + "\","
                + "\"message\":\"請求太頻繁，請稍後再試。\"}");
    }

    private Bucket newBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(requestsPerMinute)
                .refillGreedy(requestsPerMinute, Duration.ofMinutes(1))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    /**
     * Extracts client IP address from request, considering proxy headers.
     *
     * Security note: X-Forwarded-For can be spoofed. This implementation
     * takes the leftmost IP but limits the header to prevent abuse.
     * For production, configure trusted proxy IPs based on your infrastructure.
     *
     * @contract
     *   - pre: request != null
     *   - post: Returns client IP (from X-Forwarded-For or remote addr)
     *
     * @param request The HTTP request
     * @return The client IP address
     */
    private String getClientIP(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isEmpty()) {
            // Limit header length to prevent abuse (max ~100 IPs)
            if (xForwardedFor.length() > 2000) {
                log.warn("Suspiciously long X-Forwarded-For header, using remote addr");
                return request.getRemoteAddr();
            }
            // X-Forwarded-For can contain multiple IPs; take the first (client) IP
            String clientIp = xForwardedFor.split(",")[0].trim();
            // Basic validation: IP should be reasonable length
            if (clientIp.length() > 45) { // Max IPv6 length
                return request.getRemoteAddr();
            }
            return clientIp;
        }
        return request.getRemoteAddr();
    }
}
