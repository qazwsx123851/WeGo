package com.wego.controller.web;

import com.wego.exception.ListenerGoneException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * @contract
 *   - tests: EmitterListener — what it does once the connection is over. What it writes
 *            while the connection is open is TripEventsControllerTest's.
 */
@DisplayName("EmitterListener")
class EmitterListenerTest {

    @Test
    @DisplayName("before the connection is over, telling it something does not fail")
    void open() {
        EmitterListener listener = new EmitterListener(new SseEmitter(1000L));

        assertThatCode(() -> {
            listener.greet("k3f9-12", 4000);
            listener.changed("route", "阿哲", "k3f9-13");
            listener.beat();
        }).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("once closed, telling it something says the listener is gone, so the hub drops it")
    void closed() {
        EmitterListener listener = new EmitterListener(new SseEmitter(1000L));

        listener.close();

        assertThatThrownBy(() -> listener.changed("route", "阿哲", "k3f9-13")).isInstanceOf(ListenerGoneException.class);
        assertThatThrownBy(listener::beat).isInstanceOf(ListenerGoneException.class);
        assertThatCode(listener::close).as("closing twice is harmless").doesNotThrowAnyException();
    }

    @Test
    @DisplayName("an emitter that was completed elsewhere is gone too")
    void completedElsewhere() {
        SseEmitter emitter = new SseEmitter(1000L);
        EmitterListener listener = new EmitterListener(emitter);
        AtomicInteger over = new AtomicInteger();
        listener.whenOver(over::incrementAndGet);

        emitter.complete();

        assertThatThrownBy(listener::beat).isInstanceOf(ListenerGoneException.class);
    }
}
