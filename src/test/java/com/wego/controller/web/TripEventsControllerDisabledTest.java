package com.wego.controller.web;

import com.wego.domain.permission.PermissionChecker;
import com.wego.entity.User;
import com.wego.security.UserPrincipal;
import com.wego.service.TripEventHub;
import com.wego.service.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Listening to a trip with live updates turned off (`wego.features.live-updates`). The
 * pages do not ask (LiveUpdatesAdviceTest); this is what a page that was already open, or
 * anything else that asks, gets.
 *
 * @contract
 *   - tests: TripEventsController with FeatureFlags#isLiveUpdates false
 */
@WebMvcTest(TripEventsController.class)
@ActiveProfiles("test")
@TestPropertySource(properties = "wego.features.live-updates=false")
@DisplayName("TripEventsController with live updates turned off")
class TripEventsControllerDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TripEventHub hub;

    @MockitoBean
    private PermissionChecker permissionChecker;

    @MockitoBean
    private UserService userService;

    @Test
    @DisplayName("a member gets 404, as if the address did not exist: the browser stops trying, and nobody is subscribed")
    void notFound() throws Exception {
        UUID tripId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserPrincipal principal = new UserPrincipal(User.builder()
                .id(userId).email("test@example.com").nickname("小明").provider("google").providerId("google-id")
                .build());
        when(permissionChecker.canView(tripId, userId)).thenReturn(true);

        mockMvc.perform(get("/trips/" + tripId + "/events?tab=0123456789abcdef")
                        .with(oauth2Login().oauth2User(principal))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isNotFound())
                .andExpect(request().asyncNotStarted());

        verify(hub, never()).subscribe(any(), any(), any(), any());
    }
}
