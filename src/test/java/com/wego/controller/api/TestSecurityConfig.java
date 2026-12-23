package com.wego.controller.api;

import com.wego.config.SecurityConfig;
import com.wego.security.CustomOAuth2UserService;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * The security rules for a controller test (@WebMvcTest): the real ones.
 *
 * A slice test does not load SecurityConfig by itself. This brings it in, with a stand-in
 * for the one collaborator it needs that the slice does not have, so a test of an endpoint
 * sees what production does to a request that is not signed in or carries no CSRF token —
 * not a second copy of the rules that can drift from them.
 *
 * @contract
 *   - post: the security filter chain is SecurityConfig's
 */
@TestConfiguration
@Import(SecurityConfig.class)
public class TestSecurityConfig {

    /** Signing in with Google is not exercised by these tests; SecurityConfig only needs it to exist. */
    @Bean
    CustomOAuth2UserService customOAuth2UserService() {
        return Mockito.mock(CustomOAuth2UserService.class);
    }
}
