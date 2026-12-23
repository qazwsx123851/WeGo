package com.wego.service.external;

import java.util.List;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import org.springframework.web.client.ResponseExtractor;
import org.springframework.web.client.RequestCallback;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.wego.exception.ListenerGoneException;
import com.wego.config.GeminiProperties;
import org.slf4j.LoggerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GeminiClientImpl")
class GeminiClientImplTest {

    @Mock
    private RestTemplate restTemplate;

    private GeminiClientImpl client;
    private GeminiProperties properties;

    private static final String SUCCESS_RESPONSE = """
            {
                "candidates": [{
                    "content": {
                        "parts": [{"text": "推薦你去鼎泰豐！"}],
                        "role": "model"
                    }
                }]
            }
            """;

    private static final String ERROR_RESPONSE = """
            {
                "error": {
                    "code": 400,
                    "message": "API key not valid",
                    "status": "INVALID_ARGUMENT"
                }
            }
            """;

    private static final String EMPTY_CANDIDATES_RESPONSE = """
            {
                "candidates": []
            }
            """;

    @BeforeEach
    void setUp() {
        properties = new GeminiProperties();
        properties.setApiKey("test-api-key");
        properties.setModel("gemini-4-hydrogen");
        properties.setEnabled(true);
        client = new GeminiClientImpl(properties, restTemplate);
    }

    private static final String USAGE =
            "\"usageMetadata\":{\"promptTokenCount\":812,\"candidatesTokenCount\":40,\"thoughtsTokenCount\":230,\"totalTokenCount\":1082}";
    private static final String USAGE_LINE = "Gemini usage: prompt=812, reply=40, thoughts=230, total=1082";

    /** Makes the call and returns every line the client logged at info or above. */
    private static List<String> logOf(Runnable call) {
        Logger logger = (Logger) LoggerFactory.getLogger(GeminiClientImpl.class);
        Level before = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.INFO);
        try {
            call.run();
            return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(before);
        }
    }

    @Nested
    @DisplayName("chat")
    class Chat {

        @Test
        @DisplayName("should return reply on successful API call")
        void shouldReturnReplyOnSuccess() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            String reply = client.chat("You are a travel assistant", "推薦餐廳");

            assertThat(reply).isEqualTo("推薦你去鼎泰豐！");
        }

        @Test
        @DisplayName("logs the token counts of the response, the model's thinking included")
        void logsUsage() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"好。\"}]}}]," + USAGE + "}"));

            List<String> lines = logOf(() -> client.chat("system", "午餐吃什麼"));

            assertThat(lines).contains(USAGE_LINE);
        }

        @Test
        @DisplayName("logs no token counts when the response carries none")
        void noUsageNoLine() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            List<String> lines = logOf(() -> client.chat("system", "午餐吃什麼"));

            assertThat(lines).noneMatch(line -> line.startsWith("Gemini usage"));
        }

        @Test
        @DisplayName("should include system prompt and user message in request body")
        void shouldIncludePromptsInRequest() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            client.chat("System instruction", "User question");

            ArgumentCaptor<HttpEntity<String>> captor = ArgumentCaptor.forClass(HttpEntity.class);
            verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));

            String body = captor.getValue().getBody();
            assertThat(body).contains("System instruction");
            assertThat(body).contains("User question");
            assertThat(body).contains("system_instruction");
        }

        @Test
        @DisplayName("should include API key in header and model in URL")
        void shouldIncludeApiKeyInHeader() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            client.chat("prompt", "message");

            ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<HttpEntity<String>> entityCaptor = ArgumentCaptor.forClass(HttpEntity.class);
            verify(restTemplate).postForEntity(urlCaptor.capture(), entityCaptor.capture(), eq(String.class));

            // API key should be in header, not URL
            assertThat(urlCaptor.getValue()).doesNotContain("test-api-key");
            assertThat(urlCaptor.getValue()).contains("gemini-4-hydrogen");
            assertThat(entityCaptor.getValue().getHeaders().getFirst("x-goog-api-key")).isEqualTo("test-api-key");
        }

        @Test
        @DisplayName("should throw GeminiException on API error response")
        void shouldThrowOnApiError() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(ERROR_RESPONSE));

            assertThatThrownBy(() -> client.chat("prompt", "message"))
                    .isInstanceOf(GeminiException.class)
                    .hasMessageContaining("API key not valid");
        }

        @Test
        @DisplayName("should throw invalidApiKey on 403 error response")
        void shouldThrowInvalidApiKeyOn403() {
            String error403Response = """
                    {
                        "error": {
                            "code": 403,
                            "message": "Forbidden",
                            "status": "PERMISSION_DENIED"
                        }
                    }
                    """;
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(error403Response));

            assertThatThrownBy(() -> client.chat("prompt", "message"))
                    .isInstanceOf(GeminiException.class)
                    .satisfies(e -> assertThat(((GeminiException) e).getErrorCode()).isEqualTo("INVALID_API_KEY"));
        }

        @Test
        @DisplayName("should throw GeminiException on empty candidates")
        void shouldThrowOnEmptyCandidates() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(EMPTY_CANDIDATES_RESPONSE));

            assertThatThrownBy(() -> client.chat("prompt", "message"))
                    .isInstanceOf(GeminiException.class)
                    .hasMessageContaining("No candidates");
        }

        @Test
        @DisplayName("should throw GeminiException on network error")
        void shouldThrowOnNetworkError() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenThrow(new ResourceAccessException("Connection refused"));

            assertThatThrownBy(() -> client.chat("prompt", "message"))
                    .isInstanceOf(GeminiException.class);
        }

        @Test
        @DisplayName("should throw timeout GeminiException on timeout")
        void shouldThrowTimeoutOnTimeout() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenThrow(new ResourceAccessException("Read timed out",
                            new SocketTimeoutException("Read timed out")));

            assertThatThrownBy(() -> client.chat("prompt", "message"))
                    .isInstanceOf(GeminiException.class)
                    .satisfies(e -> assertThat(((GeminiException) e).getErrorCode()).isEqualTo("TIMEOUT"));
        }

        @Test
        @DisplayName("should include generationConfig with maxOutputTokens in request body")
        void shouldIncludeGenerationConfig() {
            properties.setMaxOutputTokens(1500);
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            client.chat("prompt", "message");

            ArgumentCaptor<HttpEntity<String>> captor = ArgumentCaptor.forClass(HttpEntity.class);
            verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));

            String body = captor.getValue().getBody();
            assertThat(body).contains("generationConfig");
            assertThat(body).contains("\"maxOutputTokens\":1500");
        }

        @Test
        @DisplayName("should truncate response exceeding 5000 characters")
        void shouldTruncateLongResponse() {
            String longText = "A".repeat(6000);
            String longResponse = """
                    {
                        "candidates": [{
                            "content": {
                                "parts": [{"text": "%s"}],
                                "role": "model"
                            }
                        }]
                    }
                    """.formatted(longText);

            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(longResponse));

            String reply = client.chat("prompt", "message");

            assertThat(reply.length()).isLessThan(6000);
            assertThat(reply).endsWith("…(回覆已截斷)");
        }
    }

    @Nested
    @DisplayName("Search grounding")
    class SearchGrounding {

        @Test
        @DisplayName("should include google_search tool when global enabled AND request enabled")
        void shouldIncludeToolsWhenBothEnabled() {
            properties.setSearchGroundingEnabled(true);
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            client.chatWithMetadata("prompt", "message", true);

            ArgumentCaptor<HttpEntity<String>> captor = ArgumentCaptor.forClass(HttpEntity.class);
            verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));

            String body = captor.getValue().getBody();
            assertThat(body).contains("\"tools\"");
            assertThat(body).contains("\"google_search\"");
        }

        @Test
        @DisplayName("should not include tools when global enabled but request disabled")
        void shouldNotIncludeToolsWhenRequestDisabled() {
            properties.setSearchGroundingEnabled(true);
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            client.chatWithMetadata("prompt", "message", false);

            ArgumentCaptor<HttpEntity<String>> captor = ArgumentCaptor.forClass(HttpEntity.class);
            verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));

            String body = captor.getValue().getBody();
            assertThat(body).doesNotContain("\"tools\"");
            assertThat(body).doesNotContain("\"google_search\"");
        }

        @Test
        @DisplayName("should not include tools when global disabled even if request enabled")
        void shouldNotIncludeToolsWhenGlobalDisabled() {
            properties.setSearchGroundingEnabled(false);
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            client.chatWithMetadata("prompt", "message", true);

            ArgumentCaptor<HttpEntity<String>> captor = ArgumentCaptor.forClass(HttpEntity.class);
            verify(restTemplate).postForEntity(anyString(), captor.capture(), eq(String.class));

            String body = captor.getValue().getBody();
            assertThat(body).doesNotContain("\"tools\"");
            assertThat(body).doesNotContain("\"google_search\"");
        }

        @Test
        @DisplayName("should extract grounding sources from response metadata")
        void shouldExtractGroundingSources() {
            String responseWithGrounding = """
                    {
                        "candidates": [{
                            "content": {
                                "parts": [{"text": "東京明天天氣晴朗"}],
                                "role": "model"
                            },
                            "groundingMetadata": {
                                "webSearchQueries": ["東京明天天氣"],
                                "groundingChunks": [
                                    {"web": {"uri": "https://weather.example.com/tokyo", "title": "東京天氣預報"}},
                                    {"web": {"uri": "https://news.example.com/weather", "title": "天氣新聞"}}
                                ]
                            }
                        }]
                    }
                    """;

            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(responseWithGrounding));

            GeminiClient.GeminiChatResult result = client.chatWithMetadata("prompt", "message");

            assertThat(result.reply()).isEqualTo("東京明天天氣晴朗");
            assertThat(result.sources()).hasSize(2);
            assertThat(result.sources().get(0).title()).isEqualTo("東京天氣預報");
            assertThat(result.sources().get(0).uri()).isEqualTo("https://weather.example.com/tokyo");
            assertThat(result.sources().get(1).title()).isEqualTo("天氣新聞");
        }

        @Test
        @DisplayName("should return empty sources when no grounding metadata")
        void shouldReturnEmptySourcesWhenNoGrounding() {
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            GeminiClient.GeminiChatResult result = client.chatWithMetadata("prompt", "message");

            assertThat(result.reply()).isEqualTo("推薦你去鼎泰豐！");
            assertThat(result.sources()).isEmpty();
        }

        @Test
        @DisplayName("should handle grounding metadata with empty chunks")
        void shouldHandleEmptyGroundingChunks() {
            String responseWithEmptyChunks = """
                    {
                        "candidates": [{
                            "content": {
                                "parts": [{"text": "回覆內容"}],
                                "role": "model"
                            },
                            "groundingMetadata": {
                                "groundingChunks": []
                            }
                        }]
                    }
                    """;

            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(responseWithEmptyChunks));

            GeminiClient.GeminiChatResult result = client.chatWithMetadata("prompt", "message");

            assertThat(result.reply()).isEqualTo("回覆內容");
            assertThat(result.sources()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Circuit breaker")
    class CircuitBreaker {

        @Test
        @DisplayName("should open circuit breaker after consecutive failures")
        void shouldOpenAfterConsecutiveFailures() {
            properties.setCircuitBreakerFailureThreshold(3);
            properties.setCircuitBreakerCooldownMinutes(5);

            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenThrow(new ResourceAccessException("Connection refused"));

            // First 3 calls should throw network error
            for (int i = 0; i < 3; i++) {
                assertThatThrownBy(() -> client.chat("prompt", "message"))
                        .isInstanceOf(GeminiException.class)
                        .satisfies(e -> assertThat(((GeminiException) e).getErrorCode()).isEqualTo("NETWORK_ERROR"));
            }

            // 4th call should throw circuit breaker open
            assertThatThrownBy(() -> client.chat("prompt", "message"))
                    .isInstanceOf(GeminiException.class)
                    .satisfies(e -> assertThat(((GeminiException) e).getErrorCode()).isEqualTo("CIRCUIT_BREAKER_OPEN"));
        }

        @Test
        @DisplayName("should reset circuit breaker on success")
        void shouldResetOnSuccess() {
            properties.setCircuitBreakerFailureThreshold(3);
            properties.setCircuitBreakerCooldownMinutes(5);

            // 2 failures (below threshold)
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenThrow(new ResourceAccessException("Connection refused"));

            for (int i = 0; i < 2; i++) {
                assertThatThrownBy(() -> client.chat("prompt", "message"))
                        .isInstanceOf(GeminiException.class);
            }

            // Then success
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(SUCCESS_RESPONSE));

            String reply = client.chat("prompt", "message");
            assertThat(reply).isEqualTo("推薦你去鼎泰豐！");

            // 2 more failures should not trigger circuit breaker (counter was reset)
            when(restTemplate.postForEntity(anyString(), any(HttpEntity.class), eq(String.class)))
                    .thenThrow(new ResourceAccessException("Connection refused"));

            for (int i = 0; i < 2; i++) {
                assertThatThrownBy(() -> client.chat("prompt", "message"))
                        .isInstanceOf(GeminiException.class)
                        .satisfies(e -> assertThat(((GeminiException) e).getErrorCode()).isEqualTo("NETWORK_ERROR"));
            }
        }
    }

    @Nested
    @DisplayName("streamChat")
    class StreamChat {

        private static String piece(String text) {
            return "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + text + "\"}],\"role\":\"model\"}}]}\n\n";
        }

        /** Answers the streamed call with this body, read the way the real client reads it. */
        private void modelStreams(String body) {
            when(restTemplate.execute(anyString(), eq(HttpMethod.POST), any(RequestCallback.class), any(ResponseExtractor.class)))
                    .thenAnswer(call -> {
                        ResponseExtractor<?> extractor = call.getArgument(3);
                        return extractor.extractData(new MockClientHttpResponse(body.getBytes(StandardCharsets.UTF_8), HttpStatus.OK));
                    });
        }

        @Test
        @DisplayName("hands over each piece in order and returns them joined")
        void piecesInOrder() {
            modelStreams(piece("午餐") + piece("可以去") + piece("一蘭。"));
            List<String> pieces = new ArrayList<>();

            GeminiClient.GeminiChatResult result = client.streamChat("system", "午餐吃什麼", false, pieces::add);

            assertThat(pieces).containsExactly("午餐", "可以去", "一蘭。");
            assertThat(result.reply()).isEqualTo("午餐可以去一蘭。");
            assertThat(result.sources()).isEmpty();
        }

        @Test
        @DisplayName("asks the streaming address, for an event stream, with the key in a header")
        void request() throws Exception {
            modelStreams(piece("好。"));

            client.streamChat("system", "午餐吃什麼", false, text -> { });

            ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<RequestCallback> callback = ArgumentCaptor.forClass(RequestCallback.class);
            verify(restTemplate).execute(url.capture(), eq(HttpMethod.POST), callback.capture(), any(ResponseExtractor.class));
            assertThat(url.getValue())
                    .isEqualTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:streamGenerateContent?alt=sse")
                    .doesNotContain("test-api-key");

            MockClientHttpRequest sent = new MockClientHttpRequest();
            callback.getValue().doWithRequest(sent);
            assertThat(sent.getHeaders().getFirst("x-goog-api-key")).isEqualTo("test-api-key");
            assertThat(sent.getHeaders().getAccept()).containsExactly(MediaType.TEXT_EVENT_STREAM);
            assertThat(sent.getBodyAsString(StandardCharsets.UTF_8)).contains("午餐吃什麼").contains("system_instruction");
        }

        @Test
        @DisplayName("takes the sources from whichever piece carries them, and skips the model's thinking")
        void sourcesAndThoughts() {
            modelStreams(
                    "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"想一下\",\"thought\":true},{\"text\":\"天氣晴。\"}]}}]}\n\n"
                    + ": a comment\n\n"
                    + "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"記得防曬。\"}]},\"finishReason\":\"STOP\","
                    + "\"groundingMetadata\":{\"groundingChunks\":[{\"web\":{\"title\":\"氣象局\",\"uri\":\"https://example.com/weather\"}}]}}]}\n\n"
                    + "data: {\"candidates\":[{\"content\":{\"parts\":[]}}],\"usageMetadata\":{}}\n\n");
            List<String> pieces = new ArrayList<>();

            GeminiClient.GeminiChatResult result = client.streamChat("system", "天氣", true, pieces::add);

            assertThat(pieces).containsExactly("天氣晴。", "記得防曬。");
            assertThat(result.sources()).containsExactly(new GeminiClient.GeminiChatResult.SearchSource("氣象局", "https://example.com/weather"));
        }

        @Test
        @DisplayName("logs the token counts once, the last ones, also when they come after the text")
        void logsUsage() {
            modelStreams(
                    "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"好。\"}]}}],"
                    + "\"usageMetadata\":{\"promptTokenCount\":812,\"totalTokenCount\":812}}\n\n"
                    + "data: {\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"STOP\"}]," + USAGE + "}\n\n");

            List<String> lines = logOf(() -> client.streamChat("system", "午餐吃什麼", false, text -> { }));

            assertThat(lines).filteredOn(line -> line.startsWith("Gemini usage")).containsExactly(USAGE_LINE);
        }

        @Test
        @DisplayName("an error in the middle of the stream fails the call; what was handed over stays handed over")
        void errorMidStream() {
            modelStreams(piece("午餐") + "data: {\"error\":{\"code\":503,\"message\":\"overloaded\"}}\n\n" + piece("不會讀到"));
            List<String> pieces = new ArrayList<>();

            assertThatThrownBy(() -> client.streamChat("system", "午餐", false, pieces::add))
                    .isInstanceOf(GeminiException.class)
                    .hasMessageContaining("overloaded");
            assertThat(pieces).containsExactly("午餐");
        }

        @Test
        @DisplayName("a stream without any text, or with a line that is not JSON, fails the call")
        void emptyOrBroken() {
            modelStreams("data: {\"candidates\":[{\"content\":{\"parts\":[]}}]}\n\n");
            assertThatThrownBy(() -> client.streamChat("system", "午餐", false, text -> { }))
                    .isInstanceOf(GeminiException.class);

            modelStreams("data: {not json\n\n");
            assertThatThrownBy(() -> client.streamChat("system", "午餐", false, text -> { }))
                    .isInstanceOf(GeminiException.class);
        }

        @Test
        @DisplayName("a silence longer than the read timeout is a timeout")
        void readTimeout() {
            when(restTemplate.execute(anyString(), eq(HttpMethod.POST), any(RequestCallback.class), any(ResponseExtractor.class)))
                    .thenThrow(new ResourceAccessException("I/O error", new SocketTimeoutException("Read timed out")));

            assertThatThrownBy(() -> client.streamChat("system", "午餐", false, text -> { }))
                    .isInstanceOf(GeminiException.class)
                    .satisfies(e -> assertThat(((GeminiException) e).getErrorCode()).isEqualTo("TIMEOUT"));
        }

        @Test
        @DisplayName("cuts an answer that is too long, with a note at the cut, and hands over nothing after it")
        void tooLong() {
            modelStreams(piece("長".repeat(4000)) + piece("長".repeat(4000)) + piece("更多"));
            List<String> pieces = new ArrayList<>();

            GeminiClient.GeminiChatResult result = client.streamChat("system", "午餐", false, pieces::add);

            assertThat(pieces).hasSize(2);
            assertThat(result.reply()).startsWith("長".repeat(5000)).endsWith("…(回覆已截斷)").hasSize(5000 + "…(回覆已截斷)".length());
            assertThat(String.join("", pieces)).isEqualTo(result.reply());
        }

        @Test
        @DisplayName("a listener that went away stops the reading and is not the model's failure: the circuit stays closed")
        void listenerGoneIsNotAFailure() {
            properties.setCircuitBreakerFailureThreshold(3);
            properties.setCircuitBreakerCooldownMinutes(5);
            modelStreams(piece("午餐") + piece("可以去") + piece("一蘭。"));

            for (int i = 0; i < 5; i++) {
                List<String> pieces = new ArrayList<>();
                assertThatThrownBy(() -> client.streamChat("system", "午餐", false, text -> {
                    pieces.add(text);
                    throw new ListenerGoneException();
                })).isInstanceOf(ListenerGoneException.class);
                assertThat(pieces).containsExactly("午餐");
            }

            // Five people closed the panel; the next one is still answered
            List<String> pieces = new ArrayList<>();
            client.streamChat("system", "午餐", false, pieces::add);
            assertThat(pieces).hasSize(3);
        }

        @Test
        @DisplayName("failed streams do count: after the threshold the circuit opens for both kinds of call")
        void failuresOpenTheCircuit() {
            properties.setCircuitBreakerFailureThreshold(3);
            properties.setCircuitBreakerCooldownMinutes(5);
            modelStreams("data: {\"error\":{\"code\":500,\"message\":\"down\"}}\n\n");

            for (int i = 0; i < 3; i++) {
                assertThatThrownBy(() -> client.streamChat("system", "午餐", false, text -> { }))
                        .isInstanceOf(GeminiException.class);
            }

            assertThatThrownBy(() -> client.streamChat("system", "午餐", false, text -> { }))
                    .isInstanceOf(GeminiException.class)
                    .satisfies(e -> assertThat(((GeminiException) e).getErrorCode()).isEqualTo("CIRCUIT_BREAKER_OPEN"));
            assertThatThrownBy(() -> client.chat("system", "午餐"))
                    .isInstanceOf(GeminiException.class)
                    .satisfies(e -> assertThat(((GeminiException) e).getErrorCode()).isEqualTo("CIRCUIT_BREAKER_OPEN"));
        }
    }
}
