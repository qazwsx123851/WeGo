package com.wego.service.external;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.wego.config.GeminiProperties;
import com.wego.exception.ListenerGoneException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Real implementation of GeminiClient that calls Gemini REST API.
 *
 * @contract
 *   - pre: GeminiProperties must be configured with valid apiKey
 *   - post: All API calls include API key in header
 *   - throws: GeminiException on API errors or invalid responses
 *
 * @see GeminiClient
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "wego.external-api.gemini.enabled",
        havingValue = "true"
)
public class GeminiClientImpl implements GeminiClient {

    private static final String API_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent";
    /** The same request, answered as server-sent events: one JSON object per piece. */
    private static final String STREAM_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:streamGenerateContent?alt=sse";
    private static final int MAX_REPLY_LENGTH = 5000;
    private static final String TRUNCATED = "…(回覆已截斷)";

    private final GeminiProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    // Circuit breaker state
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong circuitOpenedAt = new AtomicLong(0);

    @org.springframework.beans.factory.annotation.Autowired
    public GeminiClientImpl(GeminiProperties properties,
                            @org.springframework.beans.factory.annotation.Qualifier("geminiRestTemplate") RestTemplate restTemplate) {
        this.properties = properties;
        this.restTemplate = restTemplate;
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public GeminiChatResult chatWithMetadata(String systemPrompt, String userMessage, boolean useSearchGrounding) {
        checkCircuitBreaker();

        boolean effectiveGrounding = properties.isSearchGroundingEnabled() && useSearchGrounding;
        log.debug("Sending chat request to Gemini model: {}", properties.getModel());

        String url = String.format(API_URL, properties.getModel());

        String requestBody = buildRequestBody(systemPrompt, userMessage, effectiveGrounding);
        log.info("Gemini request: model={}, searchGrounding={} (requested={}, global={}), bodyLength={}",
                properties.getModel(), effectiveGrounding, useSearchGrounding,
                properties.isSearchGroundingEnabled(), requestBody.length());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-goog-api-key", properties.getApiKey());

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    url,
                    new HttpEntity<>(requestBody, headers),
                    String.class
            );

            String responseBody = response.getBody();
            GeminiChatResult result = extractResult(responseBody);
            recordSuccess();
            boolean hasGrounding = responseBody != null && responseBody.contains("groundingMetadata");
            log.info("Gemini response: {} chars, {} sources, hasGroundingMetadata={}",
                    result.reply().length(), result.sources().size(), hasGrounding);
            return result;

        } catch (GeminiException e) {
            recordFailure();
            throw e;
        } catch (RestClientException e) {
            recordFailure();
            log.error("HTTP error calling Gemini API: {}", e.getMessage());
            Throwable cause = e.getMostSpecificCause();
            if (cause instanceof java.net.SocketTimeoutException) {
                throw GeminiException.timeout();
            }
            throw GeminiException.networkError(e);
        } catch (Exception e) {
            recordFailure();
            log.error("Error calling Gemini API: {}", e.getMessage(), e);
            throw GeminiException.apiError("Failed to get response: " + e.getMessage());
        }
    }

    /**
     * Reads the answer while the model writes it.
     *
     * The response is a `text/event-stream`: each `data:` line is a GenerateContentResponse
     * with the next part of the text; the sources of a search come with one of them
     * (usually the last). The read timeout of the HTTP client (30 s) applies between two
     * pieces, not to the whole answer.
     *
     * @contract
     *   - pre, post, throws: as GeminiClient#streamChat
     *   - post: a ListenerGoneException from onText ends the reading, closes the connection
     *           and does not count towards the circuit breaker: the model did nothing wrong
     */
    @Override
    public GeminiChatResult streamChat(String systemPrompt, String userMessage, boolean useSearchGrounding,
                                       Consumer<String> onText) {
        checkCircuitBreaker();

        boolean effectiveGrounding = properties.isSearchGroundingEnabled() && useSearchGrounding;
        String url = String.format(STREAM_URL, properties.getModel());
        byte[] requestBody = buildRequestBody(systemPrompt, userMessage, effectiveGrounding)
                .getBytes(StandardCharsets.UTF_8);
        log.info("Gemini stream request: model={}, searchGrounding={}, bodyLength={}",
                properties.getModel(), effectiveGrounding, requestBody.length);

        try {
            GeminiChatResult result = restTemplate.execute(url, HttpMethod.POST,
                    request -> {
                        request.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                        request.getHeaders().setAccept(List.of(MediaType.TEXT_EVENT_STREAM));
                        request.getHeaders().set("x-goog-api-key", properties.getApiKey());
                        request.getBody().write(requestBody);
                    },
                    response -> readStream(response.getBody(), onText));
            recordSuccess();
            log.info("Gemini stream response: {} chars, {} sources", result.reply().length(), result.sources().size());
            return result;

        } catch (ListenerGoneException e) {
            throw e;
        } catch (GeminiException e) {
            recordFailure();
            throw e;
        } catch (RestClientException e) {
            recordFailure();
            log.error("HTTP error calling Gemini API (stream): {}", e.getMessage());
            Throwable cause = e.getMostSpecificCause();
            if (cause instanceof java.net.SocketTimeoutException) {
                throw GeminiException.timeout();
            }
            throw GeminiException.networkError(e);
        } catch (Exception e) {
            recordFailure();
            log.error("Error calling Gemini API (stream): {}", e.getMessage(), e);
            throw GeminiException.apiError("Failed to get response: " + e.getMessage());
        }
    }

    /**
     * @contract
     *   - post: every piece of text was handed to onText in order; returns them joined
     *   - post: text beyond MAX_REPLY_LENGTH is dropped, with a note at the cut
     *   - throws: GeminiException for an error object in the stream, a line that is not
     *             JSON, or a stream without any text
     *   - throws: IOException when reading fails (RestTemplate turns it into a
     *             ResourceAccessException; a read timeout is its cause)
     */
    private GeminiChatResult readStream(InputStream body, Consumer<String> onText) throws IOException {
        StringBuilder reply = new StringBuilder();
        List<GeminiChatResult.SearchSource> sources = List.of();
        boolean truncated = false;
        // The counts are cumulative and can come after the last text, so the last ones are logged.
        JsonNode usage = null;

        BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            if (!line.startsWith("data:")) {
                continue;
            }
            String json = line.substring("data:".length()).trim();
            if (json.isEmpty()) {
                continue;
            }
            JsonNode root;
            try {
                root = objectMapper.readTree(json);
            } catch (JacksonException e) {
                throw GeminiException.apiError("Failed to parse a piece of the stream");
            }
            throwIfError(root);
            if (hasCounts(root.path("usageMetadata"))) {
                usage = root.path("usageMetadata");
            }

            JsonNode candidate = root.path("candidates").path(0);
            List<GeminiChatResult.SearchSource> found = extractGroundingSources(candidate);
            if (!found.isEmpty()) {
                sources = found;
            }
            if ("MAX_TOKENS".equals(candidate.path("finishReason").asString(""))) {
                log.warn("Gemini response truncated by MAX_TOKENS limit");
            }

            String text = textOf(candidate);
            if (text.isEmpty() || truncated) {
                continue;
            }
            int room = MAX_REPLY_LENGTH - reply.length();
            if (text.length() > room) {
                log.warn("Gemini streamed response too long, cut at {} chars", MAX_REPLY_LENGTH);
                text = text.substring(0, room) + TRUNCATED;
                truncated = true;
            }
            reply.append(text);
            onText.accept(text);
        }

        logUsage(usage);
        if (reply.isEmpty()) {
            throw GeminiException.apiError("No text in the streamed response");
        }
        return new GeminiChatResult(reply.toString(), sources);
    }

    /** The text of a candidate's parts, without the parts that are the model's thinking. */
    private static String textOf(JsonNode candidate) {
        StringBuilder text = new StringBuilder();
        for (JsonNode part : candidate.path("content").path("parts")) {
            if (!part.path("thought").asBoolean(false)) {
                text.append(part.path("text").asString(""));
            }
        }
        return text.toString();
    }

    /**
     * Logs the token counts of a response, when it carries them. The reply and the model's
     * thinking both count towards maxOutputTokens, so `thoughts` is what to look at when
     * replies come back cut or empty.
     */
    private static void logUsage(JsonNode usage) {
        if (!hasCounts(usage)) {
            return;
        }
        log.info("Gemini usage: prompt={}, reply={}, thoughts={}, total={}",
                usage.path("promptTokenCount").asInt(0), usage.path("candidatesTokenCount").asInt(0),
                usage.path("thoughtsTokenCount").asInt(0), usage.path("totalTokenCount").asInt(0));
    }

    /** Whether this is a usageMetadata object with something in it. */
    private static boolean hasCounts(JsonNode usage) {
        return usage != null && usage.isObject() && !usage.isEmpty();
    }

    private static void throwIfError(JsonNode root) {
        JsonNode error = root.path("error");
        if (!error.isMissingNode()) {
            if (error.path("code").asInt(0) == 403) {
                throw GeminiException.invalidApiKey();
            }
            throw GeminiException.apiError(error.path("message").asString("Unknown error"));
        }
    }

    private void checkCircuitBreaker() {
        long openedAt = circuitOpenedAt.get();
        if (openedAt > 0) {
            long cooldownMs = properties.getCircuitBreakerCooldownMinutes() * 60 * 1000L;
            if (System.currentTimeMillis() - openedAt < cooldownMs) {
                throw GeminiException.circuitBreakerOpen();
            }
            // Cooldown elapsed — allow retry (half-open)
            log.info("Gemini circuit breaker half-open, allowing retry");
        }
    }

    private void recordSuccess() {
        consecutiveFailures.set(0);
        circuitOpenedAt.set(0);
    }

    private void recordFailure() {
        int failures = consecutiveFailures.incrementAndGet();
        if (failures >= properties.getCircuitBreakerFailureThreshold()) {
            long now = System.currentTimeMillis();
            if (circuitOpenedAt.compareAndSet(0, now)) {
                log.warn("Gemini circuit breaker OPENED after {} consecutive failures", failures);
            }
        }
    }

    private String buildRequestBody(String systemPrompt, String userMessage, boolean useSearchGrounding) {
        try {
            var root = objectMapper.createObjectNode();

            var systemInstruction = objectMapper.createObjectNode();
            var systemParts = objectMapper.createObjectNode();
            systemParts.put("text", systemPrompt);
            systemInstruction.set("parts", objectMapper.createArrayNode().add(systemParts));
            root.set("system_instruction", systemInstruction);

            var contents = objectMapper.createArrayNode();
            var userContent = objectMapper.createObjectNode();
            userContent.put("role", "user");
            var userParts = objectMapper.createArrayNode();
            var textPart = objectMapper.createObjectNode();
            textPart.put("text", userMessage);
            userParts.add(textPart);
            userContent.set("parts", userParts);
            contents.add(userContent);
            root.set("contents", contents);

            var generationConfig = objectMapper.createObjectNode();
            generationConfig.put("maxOutputTokens", properties.getMaxOutputTokens());
            root.set("generationConfig", generationConfig);

            // Add Google Search grounding tool if enabled (global kill-switch AND per-request flag)
            if (useSearchGrounding) {
                var tools = objectMapper.createArrayNode();
                var googleSearchTool = objectMapper.createObjectNode();
                googleSearchTool.set("google_search", objectMapper.createObjectNode());
                tools.add(googleSearchTool);
                root.set("tools", tools);
            }

            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw GeminiException.apiError("Failed to build request: " + e.getMessage());
        }
    }

    /**
     * Extracts reply text and grounding sources from Gemini API response.
     */
    private GeminiChatResult extractResult(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);

            throwIfError(root);
            logUsage(root.path("usageMetadata"));

            JsonNode candidates = root.path("candidates");
            if (candidates.isEmpty()) {
                throw GeminiException.apiError("No candidates in response");
            }

            JsonNode firstCandidate = candidates.get(0);
            String finishReason = firstCandidate.path("finishReason").asString("");
            if ("MAX_TOKENS".equals(finishReason)) {
                log.warn("Gemini response truncated by MAX_TOKENS limit");
            }
            JsonNode parts = firstCandidate.path("content").path("parts");
            if (parts.isEmpty()) {
                throw GeminiException.apiError("No parts in response");
            }

            String reply = parts.get(0).path("text").asString("");
            if (reply.length() > MAX_REPLY_LENGTH) {
                log.warn("Gemini response too long ({} chars), truncating to {}", reply.length(), MAX_REPLY_LENGTH);
                reply = reply.substring(0, MAX_REPLY_LENGTH) + TRUNCATED;
            }

            // Extract grounding sources from groundingMetadata
            List<GeminiChatResult.SearchSource> sources = extractGroundingSources(firstCandidate);

            return new GeminiChatResult(reply, sources);
        } catch (GeminiException e) {
            throw e;
        } catch (Exception e) {
            throw GeminiException.apiError("Failed to parse response: " + e.getMessage());
        }
    }

    /**
     * Extracts search sources from groundingMetadata.groundingChunks in the response.
     * Returns empty list if no grounding metadata is present (model did not search).
     */
    private List<GeminiChatResult.SearchSource> extractGroundingSources(JsonNode candidate) {
        JsonNode groundingMetadata = candidate.path("groundingMetadata");
        if (groundingMetadata.isMissingNode()) {
            return List.of();
        }

        JsonNode chunks = groundingMetadata.path("groundingChunks");
        if (chunks.isMissingNode() || !chunks.isArray() || chunks.isEmpty()) {
            return List.of();
        }

        List<GeminiChatResult.SearchSource> sources = new ArrayList<>();
        for (JsonNode chunk : chunks) {
            JsonNode web = chunk.path("web");
            if (!web.isMissingNode()) {
                String title = web.path("title").asString("");
                String uri = web.path("uri").asString("");
                if (!uri.isEmpty()) {
                    sources.add(new GeminiChatResult.SearchSource(
                            title.isEmpty() ? uri : title, uri));
                }
            }
        }

        if (!sources.isEmpty()) {
            JsonNode queries = groundingMetadata.path("webSearchQueries");
            if (queries.isArray() && !queries.isEmpty()) {
                log.debug("Gemini used Google Search with queries: {}", queries);
            }
        }

        return List.copyOf(sources);
    }
}
