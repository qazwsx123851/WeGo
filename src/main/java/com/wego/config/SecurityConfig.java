package com.wego.config;

import jakarta.servlet.DispatcherType;
import com.wego.security.CustomOAuth2UserService;
import com.wego.domain.permission.PermissionChecker;
import com.wego.security.KnownPages;
import com.wego.security.ShareViewerFilter;
import com.wego.security.SignedInSuccessHandler;
import com.wego.security.UnknownPageEntryPoint;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import java.time.Duration;

/**
 * Spring Security Configuration.
 *
 * Configures OAuth2 login with Google, session management, CSRF protection,
 * and security headers.
 *
 * @contract
 *   - pre: Spring Security dependencies are available
 *   - post: SecurityFilterChain is configured with OAuth2, CSRF, headers, and session settings
 *   - calledBy: Spring Security auto-configuration
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomOAuth2UserService customOAuth2UserService;
    /**
     * What a page may load, and from where. Everything is this origin unless a line says
     * otherwise; a line may only ever get stricter.
     *
     * <ul>
     *   <li>script: this origin only. No inline scripts, no event-handler attributes, no
     *       eval: a page has no script of its own, and htmx's {@code hx-on}/{@code js:}
     *       are not used (ADR-004).</li>
     *   <li>style: the built stylesheet and Google Fonts' stylesheet. No inline
     *       {@code <style>}. {@code style} attributes are allowed ({@code style-src-attr}):
     *       a progress bar gets its share as a custom property from the template.</li>
     *   <li>font: Google Fonts' files.</li>
     *   <li>img: any https origin — trip covers and avatars come from Supabase and Google,
     *       map tiles from OpenStreetMap; {@code data:} and {@code blob:} for previews of a
     *       file chosen for upload.</li>
     *   <li>connect: this origin only (fetch, EventSource).</li>
     *   <li>frame: a PDF document shown inside the page comes from Supabase's storage.</li>
     *   <li>object, base, form-action, worker: none / this origin. They do not fall back
     *       to default-src (base-uri, form-action) or are named so that the intent is on
     *       record.</li>
     * </ul>
     */
    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' https://fonts.googleapis.com",
            "style-src-attr 'unsafe-inline'",
            "font-src 'self' https://fonts.gstatic.com",
            "img-src 'self' https: data: blob:",
            "connect-src 'self'",
            "frame-src 'self' https://*.supabase.co",
            "worker-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'self'");

    private final ApplicationContext applicationContext;

    /**
     * Configures the security filter chain.
     *
     * @contract
     *   - pre: HttpSecurity is injected by Spring
     *   - post: OAuth2 login enabled, public endpoints accessible
     *   - post: a trip whose share link was opened in the session can be read, not changed
     *   - post: a refused visitor gets the sign-in page, or 404 where no page exists
     *   - post: a session is kept for wego.session.signed-in-timeout once signed in
     *   - post: CSRF protection enabled with cookie-based token repository
     *   - post: Security headers configured (CSP, X-Frame-Options, etc.)
     *   - calls: HttpSecurity methods, CustomOAuth2UserService
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            // CSRF Protection - use cookie-based token for Thymeleaf integration
            .csrf(csrf -> csrf
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                // Disable CSRF for public API endpoints
                .ignoringRequestMatchers("/api/health", "/api/test/auth/**", "/api/demo/**")
            )
            // Security Headers
            .headers(headers -> {
                // Prevent clickjacking
                headers.frameOptions(frame -> frame.sameOrigin());
                // Content Security Policy
                headers.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY));
                // Referrer Policy
                headers.referrerPolicy(referrer -> referrer
                    .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)
                );
                // Permissions Policy (restrict browser features)
                headers.permissionsPolicyHeader(permissions -> permissions
                    .policy("geolocation=(self), camera=(), microphone=()")
                );
                // HSTS - force HTTPS
                headers.httpStrictTransportSecurity(hsts -> hsts
                    .includeSubDomains(true)
                    .maxAgeInSeconds(31536000)
                );
            })
            // Authorization rules
            .authorizeHttpRequests(authorize -> authorize
                // The second half of a request that answers over time (a stream): the
                // request was checked when it came in, and this dispatch only ends it. If
                // it were checked again, a session that expired while the stream was open
                // would be refused on a response that is already being sent.
                .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                // Public endpoints
                .requestMatchers(
                    "/",
                    "/login",
                    "/error",
                    "/css/**",
                    "/js/**",
                    "/images/**",
                    "/favicon.ico",
                    "/favicon.svg",
                    // The service worker and the page it shows for what was never kept
                    // (ServiceWorkerController): neither says anything about anyone, and
                    // a device whose session has ended must still get a new worker
                    "/sw.js",
                    "/offline",
                    "/.well-known/**",
                    "/api/health",
                    "/api/weather/**",
                    "/api/test/auth/**",  // Test auth endpoint (only available in test/e2e profile)
                    "/dev/**",            // Component page (DevUiController exists in dev/e2e profile only)
                    "/demo/**",
                    "/api/demo/**",
                    // Where a share link leads (ShareController). Opening one signs nobody
                    // in: it lets this browser read that one trip (ShareViewerFilter)
                    "/share",
                    "/share/*"
                ).permitAll()
                // All other requests require authentication
                .anyRequest().authenticated()
            )
            // Someone who opened a trip's share link reads that trip as the link's reader,
            // for this request only; the rules above then see a reader, not a stranger
            .addFilterBefore(new ShareViewerFilter(applicationContext.getBeanProvider(PermissionChecker.class)),
                    AuthorizationFilter.class)
            // Not signed in: the sign-in page for an address that has a page,
            // 404 for one that has none. The rules above are untouched; this
            // only chooses what a refused visitor is shown.
            .exceptionHandling(handling -> handling
                .authenticationEntryPoint(new UnknownPageEntryPoint(new KnownPages(applicationContext)))
            )
            // OAuth2 Login
            .oauth2Login(oauth2 -> oauth2
                .loginPage("/login")
                .successHandler(new SignedInSuccessHandler("/trips", signedInTimeout()))
                .failureUrl("/login?error=true")
                .userInfoEndpoint(userInfo -> userInfo
                    .userService(customOAuth2UserService)
                )
            )
            // Logout
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
            )
            // Session management
            .sessionManagement(session -> session
                .sessionFixation(fixation -> fixation.changeSessionId())
                .maximumSessions(1)
                .expiredUrl("/login?expired=true")
            );

        return http.build();
    }

    /**
     * How long a signed-in session is kept while nobody uses it.
     *
     * @contract
     *   - post: wego.session.signed-in-timeout, 7 days when it is not set
     */
    private Duration signedInTimeout() {
        return applicationContext.getEnvironment()
                .getProperty("wego.session.signed-in-timeout", Duration.class, Duration.ofDays(7));
    }
}
