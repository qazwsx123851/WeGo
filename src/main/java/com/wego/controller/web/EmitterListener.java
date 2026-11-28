package com.wego.controller.web;

import com.wego.exception.ListenerGoneException;
import com.wego.service.TripListener;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;

/**
 * An open page listening to a trip, as server-sent events:
 *
 * <pre>
 * retry: 5200
 * event: hello     data: {"at":"k3f9-12"}                         once, when connected
 * event: changed   data: {"area":"route","by":"阿哲","at":"k3f9-13"}
 * : beat                                                          every 25 seconds
 * </pre>
 *
 * `at` is the trip's position (TripEventHub#position). `retry` is how long the browser
 * waits before it connects again after the connection ends.
 *
 * @contract
 *   - invariant: once the browser is gone or the connection is over, every method but
 *                close throws ListenerGoneException and nothing is written
 *   - calledBy: TripEventsController (creates it), TripEventHub (writes to it)
 */
final class EmitterListener implements TripListener {

    private final SseEmitter emitter;
    private volatile boolean closed;
    private volatile Runnable whenOver = () -> { };

    EmitterListener(SseEmitter emitter) {
        this.emitter = emitter;
        emitter.onCompletion(this::over);
        emitter.onError(error -> over());
        // The time limit ends the connection as an ordinary end (the browser connects
        // again); without this Spring raises an AsyncRequestTimeoutException and an error
        // handler writes into the open stream
        emitter.onTimeout(() -> {
            over();
            emitter.complete();
        });
    }

    /** What to do once when the connection is over, however it ended. */
    void whenOver(Runnable task) {
        this.whenOver = task;
    }

    private void over() {
        closed = true;
        whenOver.run();
    }

    /** The first thing a page is sent: where the trip is now, and how long to wait before connecting again. */
    void greet(String position, long retryMillis) {
        send(SseEmitter.event()
            .reconnectTime(retryMillis)
            .name("hello")
            .data(Map.of("at", position), MediaType.APPLICATION_JSON));
    }

    @Override
    public void changed(String area, String by, String position) {
        send(SseEmitter.event()
            .name("changed")
            .data(Map.of("area", area, "by", by, "at", position), MediaType.APPLICATION_JSON));
    }

    @Override
    public void beat() {
        send(SseEmitter.event().comment("beat"));
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            emitter.complete();
        } catch (RuntimeException e) {
            // Already over on the container's side: nothing to end
        }
    }

    private void send(SseEmitter.SseEventBuilder event) {
        if (closed) {
            throw new ListenerGoneException();
        }
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException e) {
            // The browser closed the connection. The container reports it to Spring, which
            // completes the request: nothing to clean up here.
            closed = true;
            throw new ListenerGoneException(e);
        }
    }
}
