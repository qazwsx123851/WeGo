package com.wego.config;

import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The assistant's streamed answer with everything real except the model (the stand-in,
 * which answers in several pieces): the security rules, the thread pool, the event format.
 *
 * @contract
 *   - tests: ChatStreamApiController + ChatStreamService + ChatService + MockGeminiClient
 *            wired together, and SecurityConfig's rule for the closing dispatch of a stream
 */
@SpringBootTest
// No printing of the exchange: it would read the response's headers while the stream's own
// thread is still writing them
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@DisplayName("The assistant's streamed answer, wired together")
class AssistantStreamIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private MvcResult askDemo(MockHttpSession session, String question) throws Exception {
        return mockMvc.perform(post("/api/demo/chat/stream").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + question + "\"}"))
                .andReturn();
    }

    @Test
    @DisplayName("a visitor's question about the sample trip is answered piece by piece, then whole")
    void demoStream() throws Exception {
        MvcResult started = askDemo(new MockHttpSession(), "第二天怎麼排？");
        assertThat(started.getRequest().isAsyncStarted()).isTrue();

        // Waits until the stream has ended, then lets the container finish the request
        started.getAsyncResult(10_000);
        mockMvc.perform(asyncDispatch(started)).andExpect(status().isOk());

        String body = started.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String[] events = body.split("\n\n");
        assertThat(events.length).as("several pieces and the end").isGreaterThan(3);
        assertThat(events).allSatisfy(event -> assertThat(event).startsWith("event:"));
        assertThat(events[0]).startsWith("event:delta\ndata:{\"text\":\"");
        assertThat(events[events.length - 1]).startsWith("event:done\ndata:{\"reply\":\"");
        assertThat(body).doesNotContain("event:error");
        assertThat(started.getResponse().getContentType()).startsWith("text/event-stream");
    }

    @Test
    @DisplayName("the fourth question of a visit is refused before any stream starts")
    void demoLimit() throws Exception {
        MockHttpSession session = new MockHttpSession();
        for (int i = 0; i < 3; i++) {
            MvcResult started = askDemo(session, "問題 " + i);
            started.getAsyncResult(10_000);
            mockMvc.perform(asyncDispatch(started)).andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/demo/chat/stream").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"第四題\"}"))
                .andExpect(request().asyncNotStarted())
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));
    }

    @Test
    @DisplayName("a trip's stream needs a signed-in member: without a session nothing starts")
    void tripStreamNeedsSignIn() throws Exception {
        mockMvc.perform(post("/api/trips/00000000-0000-0000-0000-000000000001/chat/stream").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"午餐\"}"))
                .andExpect(request().asyncNotStarted())
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(302, 401));
    }

    @Test
    @DisplayName("the closing dispatch of a stream is not checked again: a session that ended meanwhile does not turn it into a sign-in redirect")
    void closingDispatchIsNotCheckedAgain() throws Exception {
        // Only the container makes an ASYNC dispatch, for a request it already let in. As a
        // first request the same address is refused (the test above). Forged here, it gets
        // past the security rules and fails later for want of a user — which a real
        // closing dispatch never reaches, because it does not call the controller again.
        MvcResult result = mockMvc.perform(post("/api/trips/00000000-0000-0000-0000-000000000001/chat/stream").with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"午餐\"}")
                .with(request -> {
                    request.setDispatcherType(DispatcherType.ASYNC);
                    return request;
                })).andReturn();

        assertThat(result.getResponse().getStatus()).isNotIn(302, 401, 403);
        assertThat(result.getResponse().getRedirectedUrl()).isNull();
    }
}
