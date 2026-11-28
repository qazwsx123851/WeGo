package com.wego.service;

import com.wego.dto.response.ChatResponse;

/**
 * Where a streamed answer of the assistant goes. The service writes to this; what is
 * behind it (an HTTP response) is the web layer's business.
 *
 * Every method throws {@link com.wego.exception.ListenerGoneException} when nobody is
 * receiving any more.
 *
 * @contract
 *   - invariant: text* then exactly one of done or failed; nothing after that
 *   - calledBy: ChatStreamService
 */
public interface ChatStreamSink {

    /** The next piece of the answer. */
    void text(String delta);

    /** The answer is complete: the whole reply and its sources. */
    void done(ChatResponse answer);

    /**
     * The model stopped answering. What was sent with {@link #text(String)} stays with
     * the receiver.
     *
     * @param timedOut true when the model took too long, false for any other failure
     */
    void failed(boolean timedOut);
}
