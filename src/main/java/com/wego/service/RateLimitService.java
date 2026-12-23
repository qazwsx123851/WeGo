package com.wego.service;

import com.wego.exception.RateLimitedException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Simple in-memory rate limiting service using a sliding window algorithm.
 * Uses Caffeine cache for automatic eviction to prevent unbounded memory growth.
 *
 * @contract
 *   - pre: key != null
 *   - post: Returns true if request is allowed, false if rate limited
 *   - throws: None (fails open on errors)
 */
@Service
@Slf4j
public class RateLimitService {

    private static final int DEFAULT_REQUESTS_PER_MINUTE = 60;
    private static final long WINDOW_SIZE_MS = 60_000L; // 1 minute

    private final Cache<String, RateLimitBucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(2))
            .maximumSize(10_000)
            .build();

    /**
     * Separate cache for absolute (non-windowed) counters.
     * Used for demo chat session limits where we need a total count, not per-minute.
     * See tryReserve / release.
     */
    private final Cache<String, AtomicInteger> absoluteCounters = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(24))
            .maximumSize(50_000)
            .build();

    /**
     * Check if a request is allowed for the given key.
     *
     * @param key The rate limit key (e.g., "places:search:userId")
     * @return true if allowed, false if rate limited
     */
    public boolean isAllowed(String key) {
        return isAllowed(key, DEFAULT_REQUESTS_PER_MINUTE);
    }

    /**
     * Check if a request is allowed for the given key with custom limit.
     *
     * @param key The rate limit key
     * @param maxRequestsPerMinute Maximum requests allowed per minute
     * @return true if allowed, false if rate limited
     */
    public boolean isAllowed(String key, int maxRequestsPerMinute) {
        RateLimitBucket bucket = buckets.get(key,
            k -> new RateLimitBucket(maxRequestsPerMinute));
        return bucket.tryAcquire();
    }

    /**
     * Counts one request for the key, and refuses it when the minute is used up.
     *
     * @contract
     *   - pre: key != null, maxRequestsPerMinute > 0
     *   - post: the request counts against the key's minute
     *   - throws: RateLimitedException when {@link #isAllowed(String, int)} says no
     */
    public void require(String key, int maxRequestsPerMinute) {
        if (!isAllowed(key, maxRequestsPerMinute)) {
            log.warn("Too many requests for {}", key);
            throw new RateLimitedException();
        }
    }

    /**
     * Takes one of a fixed number of uses (no time window), to be given back
     * with {@link #release(String)} if the use turns out not to count.
     *
     * Used for the sample trip's assistant: three questions per session, and a
     * question the assistant failed to answer is not one of them.
     *
     * @contract
     *   - pre: key != null, maxUses >= 0
     *   - post: true and the count is one higher, or false and the count is unchanged
     *   - post: of several callers at once, at most maxUses ever hold a use
     *
     * @param key The counter's key (e.g., "demo:chat:sessionId")
     * @param maxUses How many uses there are in total
     * @return true if a use was taken
     */
    public boolean tryReserve(String key, int maxUses) {
        AtomicInteger counter = absoluteCounters.get(key, k -> new AtomicInteger(0));
        while (true) {
            int used = counter.get();
            if (used >= maxUses) {
                return false;
            }
            if (counter.compareAndSet(used, used + 1)) {
                return true;
            }
        }
    }

    /**
     * Gives back a use taken with {@link #tryReserve(String, int)}.
     *
     * @contract
     *   - pre: key != null
     *   - post: the count is one lower, never below zero; an unknown key is left alone
     *
     * @param key The counter's key
     */
    public void release(String key) {
        AtomicInteger counter = absoluteCounters.getIfPresent(key);
        if (counter != null) {
            counter.updateAndGet(used -> Math.max(0, used - 1));
        }
    }

    /**
     * Get remaining requests for a key.
     *
     * @param key The rate limit key
     * @return Number of remaining requests in current window
     */
    public int getRemainingRequests(String key) {
        RateLimitBucket bucket = buckets.getIfPresent(key);
        if (bucket == null) {
            return DEFAULT_REQUESTS_PER_MINUTE;
        }
        return bucket.getRemainingRequests();
    }

    /**
     * Simple token bucket implementation for rate limiting.
     */
    static class RateLimitBucket {
        private final int maxRequests;
        private final AtomicInteger requestCount = new AtomicInteger(0);
        private volatile long windowStart;

        RateLimitBucket(int maxRequests) {
            this.maxRequests = maxRequests;
            this.windowStart = System.currentTimeMillis();
        }

        synchronized boolean tryAcquire() {
            long now = System.currentTimeMillis();

            // Reset window if expired
            if (now - windowStart >= WINDOW_SIZE_MS) {
                windowStart = now;
                requestCount.set(0);
            }

            // Check if under limit
            if (requestCount.get() < maxRequests) {
                requestCount.incrementAndGet();
                return true;
            }

            return false;
        }

        int getRemainingRequests() {
            long now = System.currentTimeMillis();
            if (now - windowStart >= WINDOW_SIZE_MS) {
                return maxRequests;
            }
            return Math.max(0, maxRequests - requestCount.get());
        }
    }
}
