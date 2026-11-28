package com.wego.controller.api;

import com.wego.dto.ApiResponse;
import com.wego.dto.request.ChatRequest;
import com.wego.dto.response.ChatResponse;
import com.wego.service.ChatService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API controller for demo AI chat (unauthenticated).
 *
 * @contract
 *   - pre: No authentication required
 *   - post: All responses follow ApiResponse format
 *   - calls: ChatService#demoChat
 */
@Slf4j
@RestController
@RequestMapping("/api/demo")
@RequiredArgsConstructor
public class DemoChatApiController {

    private final ChatService chatService;

    /**
     * Sends a demo chat message and gets an AI reply.
     *
     * @contract
     *   - pre: Request body validated (message not blank, ≤500 chars)
     *   - post: Returns 200 with AI reply
     *   - post: 429 once the session has used its questions; 503/504 when the
     *           assistant did not answer (GlobalExceptionHandler)
     *   - calls: ChatService#demoChat
     */
    @PostMapping("/chat")
    public ResponseEntity<ApiResponse<ChatResponse>> demoChat(
            @Valid @RequestBody ChatRequest request,
            HttpSession session) {
        ChatResponse response = chatService.demoChat(request.getMessage(), session.getId());
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
