package com.wego.controller.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wego.dto.request.ChatRequest;
import com.wego.dto.response.ChatResponse;
import com.wego.exception.AssistantUnavailableException;
import com.wego.exception.RateLimitedException;
import com.wego.service.ChatService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The sample trip's assistant endpoint: what each outcome looks like to the page.
 *
 * Runs without the security filters: who may reach /api/demo/** is
 * SecurityConfig's business and is covered by the E2E specs; this is about
 * the status and body of each outcome.
 *
 * @contract
 *   - tests: DemoChatApiController, and GlobalExceptionHandler for its failures
 */
@WebMvcTest(DemoChatApiController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("DemoChatApiController")
class DemoChatApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ChatService chatService;

    private String question(String text) throws Exception {
        return objectMapper.writeValueAsString(ChatRequest.builder().message(text).build());
    }

    @Test
    @DisplayName("an answer comes back as 200, asked on behalf of this session")
    void answer_is200_forThisSession() throws Exception {
        MockHttpSession session = new MockHttpSession();
        when(chatService.demoChat("第二天怎麼排？", session.getId()))
                .thenReturn(ChatResponse.builder().reply("先去淺草。").build());

        mockMvc.perform(post("/api/demo/chat").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(question("第二天怎麼排？")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.reply").value("先去淺草。"));

        verify(chatService).demoChat(eq("第二天怎麼排？"), eq(session.getId()));
    }

    @Test
    @DisplayName("out of questions is 429 with the message for the visitor")
    void outOfQuestions_is429() throws Exception {
        when(chatService.demoChat(anyString(), anyString()))
                .thenThrow(new RateLimitedException("Demo 對話次數已達上限，註冊後即可無限暢聊！"));

        mockMvc.perform(post("/api/demo/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(question("再一題")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.message").value(containsString("上限")));
    }

    @Test
    @DisplayName("an assistant that fails is 503, and the body does not say why")
    void assistantFails_is503() throws Exception {
        when(chatService.demoChat(anyString(), anyString()))
                .thenThrow(new AssistantUnavailableException(false,
                        new IllegalStateException("upstream said: secret-detail")));

        mockMvc.perform(post("/api/demo/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(question("哈囉")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("ASSISTANT_UNAVAILABLE"))
                .andExpect(content().string(not(containsString("secret-detail"))));
    }

    @Test
    @DisplayName("an assistant that takes too long is 504")
    void assistantTimesOut_is504() throws Exception {
        when(chatService.demoChat(anyString(), anyString()))
                .thenThrow(new AssistantUnavailableException(true, new IllegalStateException("slow")));

        mockMvc.perform(post("/api/demo/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(question("哈囉")))
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.errorCode").value("ASSISTANT_TIMEOUT"));
    }

    @Test
    @DisplayName("an empty question is 400 and never reaches the assistant")
    void emptyQuestion_is400() throws Exception {
        mockMvc.perform(post("/api/demo/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(question("  ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));

        verify(chatService, never()).demoChat(any(), any());
    }
}
