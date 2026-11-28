package com.wego.service.external;

import java.util.List;
import java.util.function.Consumer;

/**
 * Interface for Gemini AI API operations.
 * Allows swapping between real and mock implementations.
 *
 * @contract
 *   - All methods throw GeminiException on API failures
 *   - Mock implementation returns static travel advice
 *   - Real implementation calls Gemini REST API
 *
 * @see MockGeminiClient
 * @see GeminiClientImpl
 */
public interface GeminiClient {

    /**
     * Result of a Gemini chat call, including reply text and optional search sources.
     */
    record GeminiChatResult(String reply, List<SearchSource> sources) {
        public record SearchSource(String title, String uri) {}
    }

    /**
     * Sends a chat request to Gemini with per-request search grounding control.
     *
     * @contract
     *   - pre: systemPrompt != null and not blank
     *   - pre: userMessage != null and not blank
     *   - post: Returns reply text and optional search sources
     *   - throws: GeminiException if API call fails
     *
     * @param systemPrompt The system instruction for the AI
     * @param userMessage The user's question
     * @param useSearchGrounding whether to enable Google Search grounding for this request
     * @return The AI-generated reply with metadata
     */
    GeminiChatResult chatWithMetadata(String systemPrompt, String userMessage, boolean useSearchGrounding);

    /**
     * Sends a chat request and hands over the answer while it is written.
     *
     * The default is an answer in one piece: the whole reply is handed over once. An
     * implementation that can stream overrides this.
     *
     * @contract
     *   - pre: as chatWithMetadata; onText != null
     *   - post: onText got the reply in order, piece by piece; the pieces joined are the
     *           returned reply
     *   - post: returns the whole reply and its sources, after the last piece
     *   - throws: GeminiException if the call fails; pieces handed over before stay with
     *             the listener
     *   - throws: whatever onText throws, unchanged (ListenerGoneException stops the
     *             reading and is not a failed call)
     *
     * @param onText receives each piece of the reply as it arrives
     */
    default GeminiChatResult streamChat(String systemPrompt, String userMessage, boolean useSearchGrounding,
                                        Consumer<String> onText) {
        GeminiChatResult result = chatWithMetadata(systemPrompt, userMessage, useSearchGrounding);
        onText.accept(result.reply());
        return result;
    }

    /**
     * Sends a chat request to Gemini without search grounding.
     */
    default GeminiChatResult chatWithMetadata(String systemPrompt, String userMessage) {
        return chatWithMetadata(systemPrompt, userMessage, false);
    }

    /**
     * Sends a chat request to Gemini with a system prompt and user message.
     *
     * @contract
     *   - pre: systemPrompt != null and not blank
     *   - pre: userMessage != null and not blank
     *   - post: Returns AI-generated reply text
     *   - throws: GeminiException if API call fails
     *
     * @param systemPrompt The system instruction for the AI
     * @param userMessage The user's question
     * @return The AI-generated reply
     */
    default String chat(String systemPrompt, String userMessage) {
        return chatWithMetadata(systemPrompt, userMessage).reply();
    }
}
