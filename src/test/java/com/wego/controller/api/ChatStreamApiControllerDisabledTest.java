package com.wego.controller.api;

import com.wego.entity.User;
import com.wego.security.UserPrincipal;
import com.wego.service.ChatService;
import com.wego.service.ChatStreamService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The streamed answer with its feature turned off (`wego.features.assistant-streaming`).
 * The page then asks the endpoint that answers in one piece; that endpoint has no switch.
 *
 * @contract
 *   - tests: ChatStreamApiController with FeatureFlags#isAssistantStreaming false
 */
@WebMvcTest(ChatStreamApiController.class)
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
@TestPropertySource(properties = "wego.features.assistant-streaming=false")
@DisplayName("ChatStreamApiController with streaming turned off")
class ChatStreamApiControllerDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private ChatStreamService streams;

    @Test
    @DisplayName("both addresses answer 404, as if they did not exist, and nothing is asked")
    void notFound() throws Exception {
        UserPrincipal principal = new UserPrincipal(User.builder()
                .id(UUID.randomUUID()).email("test@example.com").nickname("Test User").provider("test").providerId("test-id")
                .build());

        for (String path : List.of("/api/trips/" + UUID.randomUUID() + "/chat/stream", "/api/demo/chat/stream")) {
            mockMvc.perform(post(path)
                            .with(oauth2Login().oauth2User(principal))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                            .content("{\"message\":\"午餐吃什麼\"}"))
                    .andExpect(status().isNotFound())
                    .andExpect(request().asyncNotStarted())
                    .andExpect(jsonPath("$.success").value(false));
        }
        verify(chatService, never()).prepare(any(), any(), any(), any(), anyBoolean());
        verify(chatService, never()).prepareDemo(any(), any());
        verify(streams, never()).start(any(), anyBoolean(), any());
    }
}
