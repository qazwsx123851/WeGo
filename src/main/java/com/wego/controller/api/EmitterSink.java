package com.wego.controller.api;

import com.wego.dto.response.ChatResponse;
import com.wego.exception.ListenerGoneException;
import com.wego.service.ChatStreamSink;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;

/**
 * A streamed answer as server-sent events:
 *
 * <pre>
 * event: delta    data: {"text":"…"}                 the next piece
 * event: done     data: {"reply":"…","sources":[…]}  the whole answer; the stream ends
 * event: error    data: {"status":504}               the model stopped (503, or 504 for
 *                                                    a timeout); the stream ends
 * </pre>
 *
 * The data is JSON so that line breaks in the text survive.
 *
 * @contract
 *   - invariant: once the browser is gone or the stream is over, every method throws
 *                ListenerGoneException and nothing is written
 *   - calledBy: ChatStreamApiController (creates it), ChatStreamService (writes to it)
 */
final class EmitterSink implements ChatStreamSink {

    private final SseEmitter emitter;
    private volatile boolean closed;

    EmitterSink(SseEmitter emitter) {
        this.emitter = emitter;
        emitter.onCompletion(() -> closed = true);
        emitter.onError(error -> closed = true);
        // The time limit ends the stream as an ordinary end; without this Spring raises an
        // AsyncRequestTimeoutException and an error handler writes into the open stream
        emitter.onTimeout(() -> {
            closed = true;
            emitter.complete();
        });
    }

    @Override
    public void text(String delta) {
        send("delta", Map.of("text", delta));
    }

    @Override
    public void done(ChatResponse answer) {
        send("done", answer);
        finish();
    }

    @Override
    public void failed(boolean timedOut) {
        send("error", Map.of("status", timedOut ? 504 : 503));
        finish();
    }

    private void send(String name, Object data) {
        if (closed) {
            throw new ListenerGoneException();
        }
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            // The browser closed the connection. The container reports it to Spring, which
            // completes the request: nothing to clean up here.
            closed = true;
            throw new ListenerGoneException(e);
        }
    }

    private void finish() {
        closed = true;
        emitter.complete();
    }
}
