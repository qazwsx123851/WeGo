package com.wego.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/**
 * Cache configuration using Caffeine.
 *
 * <p>Cache definitions:
 * <ul>
 *   <li>statistics-category: Category breakdown stats, 5 min TTL</li>
 *   <li>statistics-trend: Expense trend data, 5 min TTL</li>
 *   <li>statistics-members: Member statistics, 5 min TTL</li>
 *   <li>exchange-rate: Exchange rates, 1 hour TTL</li>
 *   <li>exchange-rate-fallback: Fallback rates, 24 hour TTL</li>
 *   <li>settlement: Settlement calculation cache, 1 min TTL</li>
 * </ul>
 *
 * @contract
 *   - pre: none
 *   - post: CacheManager configured with Caffeine caches
 */
@Configuration
@EnableCaching
public class CacheConfig {

    /**
     * Creates a cache manager with multiple caches, each with different TTL.
     *
     * @contract
     *   - pre: none
     *   - post: Returns CacheManager with all configured caches
     *
     * @return Configured CacheManager
     */
    @Bean
    public CacheManager cacheManager() {
        SimpleCacheManager cacheManager = new SimpleCacheManager();
        cacheManager.setCaches(Arrays.asList(
                // Statistics caches - 5 minute TTL
                buildCache(CacheNames.STATISTICS_CATEGORY, 5, TimeUnit.MINUTES, 500),
                buildCache(CacheNames.STATISTICS_TREND, 5, TimeUnit.MINUTES, 500),
                buildCache(CacheNames.STATISTICS_MEMBERS, 5, TimeUnit.MINUTES, 500),

                // Exchange rate caches
                buildCache(CacheNames.EXCHANGE_RATE, 1, TimeUnit.HOURS, 200),
                buildCache(CacheNames.EXCHANGE_RATE_FALLBACK, 24, TimeUnit.HOURS, 200),
                buildCache(CacheNames.EXCHANGE_RATE_ALL, 1, TimeUnit.HOURS, 50),
                buildCache(CacheNames.EXCHANGE_RATE_ALL_FALLBACK, 24, TimeUnit.HOURS, 50),

                // Weather cache - 6 hour TTL
                buildCache(CacheNames.WEATHER, 6, TimeUnit.HOURS, 200),

                // Place search/details cache - 5 minute TTL
                buildCache(CacheNames.PLACES, 5, TimeUnit.MINUTES, 500),

                // Direction cache - 10 minute TTL
                buildCache(CacheNames.DIRECTIONS, 10, TimeUnit.MINUTES, 200),

                // Settlement cache - 1 minute TTL (evicted on expense changes)
                buildCache(CacheNames.SETTLEMENT, 1, TimeUnit.MINUTES, 200),

                // Permission check cache - 5 second TTL (request-level dedup)
                buildCache(CacheNames.PERMISSION_CHECK, 5, TimeUnit.SECONDS, 500)
        ));
        return cacheManager;
    }

    /**
     * Builds a Caffeine cache with specified TTL.
     *
     * @param name Cache name
     * @param duration TTL duration
     * @param unit TTL time unit
     * @param maxSize Maximum cache size
     * @return Configured CaffeineCache
     */
    private CaffeineCache buildCache(String name, long duration, TimeUnit unit, int maxSize) {
        Cache<Object, Object> cache = Caffeine.newBuilder()
                .expireAfterWrite(duration, unit)
                .maximumSize(maxSize)
                .recordStats()
                .build();
        return new CaffeineCache(name, cache);
    }
}
