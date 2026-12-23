package com.wego.config;

import com.wego.security.ApiRateLimitFilter;
import jakarta.servlet.Filter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Puts the API's rate limit ({@link ApiRateLimitFilter}) in front of every /api/ request.
 *
 * @contract
 *   - post: /api/* is limited per client address, before any other filter runs
 */
@Configuration
public class RateLimitConfig {

    /** Default rate limit: 100 requests per minute per IP address. */
    private static final int DEFAULT_REQUESTS_PER_MINUTE = 100;

    /**
     * Requests allowed per minute per IP address.
     * Set with {@code wego.rate-limit.requests-per-minute}; the e2e profile raises it
     * because every browser of a parallel test run shares one IP address.
     */
    private final int requestsPerMinute;

    public RateLimitConfig() {
        this(DEFAULT_REQUESTS_PER_MINUTE);
    }

    /**
     * @contract
     *   - pre: requestsPerMinute > 0
     *   - throws: IllegalArgumentException otherwise (the application does not start)
     */
    @Autowired
    public RateLimitConfig(
            @Value("${wego.rate-limit.requests-per-minute:100}") int requestsPerMinute) {
        if (requestsPerMinute <= 0) {
            throw new IllegalArgumentException("wego.rate-limit.requests-per-minute must be positive");
        }
        this.requestsPerMinute = requestsPerMinute;
    }

    /**
     * @contract
     *   - post: Filter is registered with highest priority for /api/** paths
     */
    @Bean
    public FilterRegistrationBean<Filter> rateLimitFilter() {
        FilterRegistrationBean<Filter> registrationBean = new FilterRegistrationBean<>();
        registrationBean.setFilter(new ApiRateLimitFilter(requestsPerMinute));
        registrationBean.addUrlPatterns("/api/*");
        registrationBean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registrationBean.setName("rateLimitFilter");
        return registrationBean;
    }
}
