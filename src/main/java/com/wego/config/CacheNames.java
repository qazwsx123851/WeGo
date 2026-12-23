package com.wego.config;

/**
 * The names of the caches {@link CacheConfig} makes. A cache asked for by a name that is
 * not made there does not exist, and the caller then keeps nothing without saying so:
 * name a cache from here, not with a string of one's own.
 */
public final class CacheNames {

    public static final String STATISTICS_CATEGORY = "statistics-category";
    public static final String STATISTICS_TREND = "statistics-trend";
    public static final String STATISTICS_MEMBERS = "statistics-members";
    public static final String SETTLEMENT = "settlement";

    public static final String EXCHANGE_RATE = "exchange-rate";
    public static final String EXCHANGE_RATE_FALLBACK = "exchange-rate-fallback";
    public static final String EXCHANGE_RATE_ALL = "exchange-rate-all";
    public static final String EXCHANGE_RATE_ALL_FALLBACK = "exchange-rate-all-fallback";

    public static final String WEATHER = "weather";
    public static final String PLACES = "places";
    public static final String DIRECTIONS = "directions";
    public static final String PERMISSION_CHECK = "permission-check";

    private CacheNames() {
    }
}
