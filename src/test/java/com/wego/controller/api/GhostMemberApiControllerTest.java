package com.wego.controller.api;

import com.wego.entity.GhostMember;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.security.UserPrincipal;
import com.wego.service.GhostMemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Who may read a trip's placeholder members through the API.
 *
 * @contract
 *   - The list is asked for as the person signed in: the service decides with their id
 *   - Someone who is not a member gets 403 and no list
 *   - Nobody signed in: no list
 */
@WebMvcTest(GhostMemberApiController.class)
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
@DisplayName("GET /api/trips/{tripId}/ghost-members")
class GhostMemberApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GhostMemberService ghostMemberService;

    private UUID tripId;
    private UUID userId;
    private UserPrincipal userPrincipal;

    @BeforeEach
    void setUp() {
        tripId = UUID.randomUUID();
        userId = UUID.randomUUID();
        userPrincipal = new UserPrincipal(User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("Test User")
                .provider("test")
                .providerId("test-id")
                .build());
    }

    @Test
    @DisplayName("a member gets the list, asked for with their own id")
    void member() throws Exception {
        UUID ghostId = UUID.randomUUID();
        when(ghostMemberService.getActiveGhosts(tripId, userId)).thenReturn(List.of(
                GhostMember.builder().id(ghostId).tripId(tripId).displayName("阿嬤").note("坐輪椅").build()));

        mockMvc.perform(get("/api/trips/{tripId}/ghost-members", tripId)
                        .with(oauth2Login().oauth2User(userPrincipal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(ghostId.toString()))
                .andExpect(jsonPath("$.data[0].displayName").value("阿嬤"))
                .andExpect(jsonPath("$.data[0].note").value("坐輪椅"));
    }

    @Test
    @DisplayName("someone signed in who is not a member gets 403 and no list")
    void notAMember() throws Exception {
        when(ghostMemberService.getActiveGhosts(tripId, userId))
                .thenThrow(new ForbiddenException("您沒有權限查看此行程"));

        mockMvc.perform(get("/api/trips/{tripId}/ghost-members", tripId)
                        .with(oauth2Login().oauth2User(userPrincipal)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("nobody signed in: refused before the service is asked")
    void notSignedIn() throws Exception {
        when(ghostMemberService.getActiveGhosts(any(), any())).thenReturn(List.of());

        mockMvc.perform(get("/api/trips/{tripId}/ghost-members", tripId))
                .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));

        verifyNoInteractions(ghostMemberService);
    }
}
