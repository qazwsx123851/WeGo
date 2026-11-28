package com.wego.controller.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wego.dto.request.ChatRequest;
import com.wego.dto.response.ChatResponse;
import com.wego.entity.User;
import com.wego.exception.AssistantUnavailableException;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ListenerGoneException;
import com.wego.exception.RateLimitedException;
import com.wego.security.UserPrincipal;
import com.wego.service.ChatService;
import com.wego.service.ChatStreamService;
import com.wego.service.ChatStreamSink;
import com.wego.service.PreparedChat;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The assistant's streamed answer: what is refused before the stream starts (ordinary
 * JSON errors) and what the stream looks like to the page once it has.
 *
 * The security rules here are the simplified ones of TestSecurityConfig (every /api/**
 * request signed in); who may reach the demo's endpoint is SecurityConfig's business.
 *
 * @contract
 *   - tests: ChatStreamApiController, EmitterSink, and GlobalExceptionHandler for refusals
 */
@WebMvcTest(ChatStreamApiController.class)
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
@DisplayName("ChatStreamApiController")
class ChatStreamApiControllerTest {

    private static final PreparedChat CHAT = new PreparedChat("context and question", true, null, "trip");
    private static final PreparedChat DEMO_CHAT = new PreparedChat("context and question", false, "demo:chat:s", "demo");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private ChatStreamService streams;

    private UUID tripId;
    private UUID userId;
    private UserPrincipal userPrincipal;

    @BeforeEach
    void setUp() {
        tripId = UUID.randomUUID();
        userId = UUID.randomUUID();
        userPrincipal = new UserPrincipal(User.builder()
                .id(userId).email("test@example.com").nickname("Test User").provider("test").providerId("test-id")
                .build());
    }

    private MockHttpServletRequestBuilder ask(String path, Object... uriVariables) throws Exception {
        return post(path, uriVariables)
                .with(oauth2Login().oauth2User(userPrincipal))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON);
    }

    private String question(ChatRequest request) throws Exception {
        return objectMapper.writeValueAsString(request);
    }

    /** Starts a stream for the trip and returns the request with the sink the answer goes to. */
    private Started startTripStream() throws Exception {
        when(chatService.prepare(eq(tripId), eq(userId), eq("午餐吃什麼"), eq("Asia/Tokyo"), eq(true))).thenReturn(CHAT);

        MvcResult result = mockMvc.perform(ask("/api/trips/{tripId}/chat/stream", tripId)
                        .content(question(ChatRequest.builder().message("午餐吃什麼").timezone("Asia/Tokyo").searchGrounding(true).build())))
                .andExpect(request().asyncStarted())
                .andExpect(status().isOk())
                .andReturn();

        ArgumentCaptor<ChatStreamSink> sink = ArgumentCaptor.forClass(ChatStreamSink.class);
        verify(streams).start(eq(CHAT), eq(false), sink.capture());
        return new Started(result, sink.getValue());
    }

    private record Started(MvcResult result, ChatStreamSink sink) {
        String body() throws Exception {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        }
    }

    @Nested
    @DisplayName("a stream")
    class Stream {

        @Test
        @DisplayName("is an event stream that no proxy may hold back or keep")
        void headers() throws Exception {
            Started started = startTripStream();
            started.sink().text("好");

            assertThat(started.result().getResponse().getContentType()).startsWith("text/event-stream");
            assertThat(started.result().getResponse().getHeader("X-Accel-Buffering")).isEqualTo("no");
            assertThat(started.result().getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        }

        @Test
        @DisplayName("sends each piece as a delta, then the whole answer with its sources")
        void deltasThenDone() throws Exception {
            Started started = startTripStream();

            started.sink().text("午餐\n");
            started.sink().text("可以去「一蘭」。");
            started.sink().done(ChatResponse.builder().reply("午餐\n可以去「一蘭」。")
                    .sources(List.of(new ChatResponse.SearchSource("一蘭", "https://example.com/ichiran"))).build());

            assertThat(started.body()).isEqualTo(
                    "event:delta\ndata:{\"text\":\"午餐\\n\"}\n\n"
                    + "event:delta\ndata:{\"text\":\"可以去「一蘭」。\"}\n\n"
                    + "event:done\ndata:{\"reply\":\"午餐\\n可以去「一蘭」。\",\"sources\":[{\"title\":\"一蘭\",\"url\":\"https://example.com/ichiran\"}]}\n\n");
        }

        @Test
        @DisplayName("that the model does not finish ends with an error event: 504 for a timeout, 503 otherwise")
        void failure() throws Exception {
            Started timedOut = startTripStream();
            timedOut.sink().text("午餐");
            timedOut.sink().failed(true);
            assertThat(timedOut.body()).endsWith("event:error\ndata:{\"status\":504}\n\n");
        }

        @Test
        @DisplayName("says 503 for any other failure, and nothing of what went wrong")
        void otherFailure() throws Exception {
            Started failed = startTripStream();
            failed.sink().failed(false);
            assertThat(failed.body()).isEqualTo("event:error\ndata:{\"status\":503}\n\n");
        }

        @Test
        @DisplayName("takes nothing after it has ended: whoever writes is told the listener is gone")
        void nothingAfterTheEnd() throws Exception {
            Started started = startTripStream();
            started.sink().done(ChatResponse.builder().reply("好。").build());
            String sent = started.body();

            assertThatThrownBy(() -> started.sink().text("還有")).isInstanceOf(ListenerGoneException.class);
            assertThatThrownBy(() -> started.sink().failed(false)).isInstanceOf(ListenerGoneException.class);
            assertThat(started.body()).isEqualTo(sent);
        }

        @Test
        @DisplayName("that runs into its time limit just ends: no error is written into it, and the writer is stopped")
        void timeLimit() throws Exception {
            Started started = startTripStream();
            started.sink().text("午餐");

            // What the container does when the time is up
            MockAsyncContext context = (MockAsyncContext) started.result().getRequest().getAsyncContext();
            for (AsyncListener listener : context.getListeners()) {
                listener.onTimeout(new AsyncEvent(context));
            }

            assertThat(started.body()).isEqualTo("event:delta\ndata:{\"text\":\"午餐\"}\n\n");
            assertThatThrownBy(() -> started.sink().text("還有")).isInstanceOf(ListenerGoneException.class);
        }
    }

    @Nested
    @DisplayName("before the stream starts, a refusal is an ordinary JSON error")
    class Refusals {

        @Test
        @DisplayName("400 for a blank or too long question, without asking anything")
        void validation() throws Exception {
            for (String message : List.of("", "a".repeat(501))) {
                mockMvc.perform(ask("/api/trips/{tripId}/chat/stream", tripId)
                                .content(question(ChatRequest.builder().message(message).build())))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.success").value(false));
            }
            verify(chatService, never()).prepare(any(), any(), any(), any(), anyBoolean());
            verify(streams, never()).start(any(), anyBoolean(), any());
        }

        @Test
        @DisplayName("403 for someone who is not in the trip")
        void notAMember() throws Exception {
            when(chatService.prepare(eq(tripId), eq(userId), any(), any(), anyBoolean()))
                    .thenThrow(new ForbiddenException("你沒有權限存取此行程的聊天功能"));

            mockMvc.perform(ask("/api/trips/{tripId}/chat/stream", tripId)
                            .content(question(ChatRequest.builder().message("test").build())))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false));
            verify(streams, never()).start(any(), anyBoolean(), any());
        }

        @Test
        @DisplayName("429 for asking too often")
        void rateLimited() throws Exception {
            when(chatService.prepare(eq(tripId), eq(userId), any(), any(), anyBoolean()))
                    .thenThrow(new RateLimitedException("請求太頻繁，請稍後再試"));

            mockMvc.perform(ask("/api/trips/{tripId}/chat/stream", tripId)
                            .content(question(ChatRequest.builder().message("test").build())))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));
        }

        @Test
        @DisplayName("503 when too many answers are being streamed")
        void busy() throws Exception {
            when(chatService.prepare(eq(tripId), eq(userId), any(), any(), anyBoolean())).thenReturn(CHAT);
            doThrow(new AssistantUnavailableException(false, null)).when(streams).start(eq(CHAT), eq(false), any());

            mockMvc.perform(ask("/api/trips/{tripId}/chat/stream", tripId)
                            .content(question(ChatRequest.builder().message("test").build())))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.errorCode").value("ASSISTANT_UNAVAILABLE"));
        }

        @Test
        @DisplayName("401 or a redirect without a session — never a stream")
        void signedOut() throws Exception {
            mockMvc.perform(post("/api/trips/{tripId}/chat/stream", tripId).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(question(ChatRequest.builder().message("test").build())))
                    .andExpect(request().asyncNotStarted());
            verify(chatService, never()).prepare(any(), any(), any(), any(), anyBoolean());
        }
    }

    @Nested
    @DisplayName("the sample trip")
    class Demo {

        @Test
        @DisplayName("streams on behalf of the visitor's session, marked as the demo's")
        void demoStream() throws Exception {
            MockHttpSession session = new MockHttpSession();
            when(chatService.prepareDemo("第二天怎麼排？", session.getId())).thenReturn(DEMO_CHAT);

            MvcResult result = mockMvc.perform(ask("/api/demo/chat/stream").session(session)
                            .content(question(ChatRequest.builder().message("第二天怎麼排？").build())))
                    .andExpect(request().asyncStarted())
                    .andReturn();

            ArgumentCaptor<ChatStreamSink> sink = ArgumentCaptor.forClass(ChatStreamSink.class);
            verify(streams).start(eq(DEMO_CHAT), eq(true), sink.capture());
            sink.getValue().done(ChatResponse.builder().reply("先去淺草。").build());
            assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .isEqualTo("event:done\ndata:{\"reply\":\"先去淺草。\",\"sources\":null}\n\n");
        }

        @Test
        @DisplayName("429 once the session's questions are used")
        void usedUp() throws Exception {
            when(chatService.prepareDemo(any(), any())).thenThrow(new RateLimitedException("Demo 對話次數已達上限，註冊後即可無限暢聊！"));

            mockMvc.perform(ask("/api/demo/chat/stream")
                            .content(question(ChatRequest.builder().message("再一題").build())))
                    .andExpect(status().isTooManyRequests());
            verify(streams, never()).start(any(), anyBoolean(), any());
        }
    }
}
