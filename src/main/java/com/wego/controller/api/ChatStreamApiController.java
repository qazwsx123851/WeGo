package com.wego.controller.api;

import com.wego.config.FeatureFlags;
import com.wego.dto.request.ChatRequest;
import com.wego.exception.ResourceNotFoundException;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.ChatService;
import com.wego.service.ChatStreamService;
import com.wego.service.PreparedChat;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

/**
 * The assistant's answer while it is written (server-sent events; the format is in
 * EmitterSink). The endpoints that answer in one piece stay (ChatApiController,
 * DemoChatApiController): the page falls back to them.
 *
 * Everything that can refuse a question — the feature being off, validation, membership,
 * the rate limit, too many streams — happens before the stream starts, on the request's
 * thread, and is an ordinary JSON error (GlobalExceptionHandler). Once the stream has
 * started the status is 200 and a failure is an `error` event.
 *
 * @contract
 *   - pre: trip endpoint: signed in and a member of the trip; demo endpoint: anyone
 *   - post: 404 when `wego.features.assistant-streaming` is off
 *   - calls: ChatService#prepare, ChatService#prepareDemo, ChatStreamService#start
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChatStreamApiController {

    /**
     * The longest a stream stays open. The model's own limit is 30 seconds between two
     * pieces; this one is for an answer that keeps trickling.
     */
    static final long STREAM_TIMEOUT_MS = 120_000;

    private final ChatService chatService;
    private final ChatStreamService streams;
    private final FeatureFlags features;

    /**
     * @contract
     *   - pre: body validated (message not blank, ≤ 500 characters)
     *   - post: 200 text/event-stream with delta events, then done or error
     *   - post: 403 not a member; 429 asking too often; 503 too many streams; 404 feature off
     */
    @PostMapping("/trips/{tripId}/chat/stream")
    public SseEmitter stream(@PathVariable UUID tripId,
                             @Valid @RequestBody ChatRequest request,
                             @CurrentUser UserPrincipal principal,
                             HttpServletResponse response) {
        requireFeature();
        PreparedChat chat = chatService.prepare(tripId, principal.getId(), request.getMessage(),
                request.getTimezone(), request.isSearchGrounding());
        return start(chat, false, response);
    }

    /**
     * @contract
     *   - pre: body validated (message not blank, ≤ 500 characters)
     *   - post: 200 text/event-stream with delta events, then done or error
     *   - post: 429 once the session has had its questions; 503 too many streams; 404 feature off
     */
    @PostMapping("/demo/chat/stream")
    public SseEmitter demoStream(@Valid @RequestBody ChatRequest request,
                                 HttpSession session,
                                 HttpServletResponse response) {
        requireFeature();
        PreparedChat chat = chatService.prepareDemo(request.getMessage(), session.getId());
        return start(chat, true, response);
    }

    private void requireFeature() {
        if (!features.isAssistantStreaming()) {
            throw ResourceNotFoundException.withCode("NOT_FOUND", "Not found");
        }
    }

    private SseEmitter start(PreparedChat chat, boolean demo, HttpServletResponse response) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        streams.start(chat, demo, new EmitterSink(emitter));
        // A proxy must pass each piece on as it comes (nginx reads this header), and
        // nothing may keep a copy of an answer
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-store");
        return emitter;
    }
}
