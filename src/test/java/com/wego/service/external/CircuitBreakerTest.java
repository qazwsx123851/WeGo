package com.wego.service.external;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CircuitBreaker: stop asking a service that keeps failing")
class CircuitBreakerTest {

    private static final Duration COOLDOWN = Duration.ofMinutes(5);

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final CircuitBreaker breaker = new CircuitBreaker("test", () -> 3, () -> COOLDOWN, now::get);

    private void fail(int times) {
        for (int i = 0; i < times; i++) {
            breaker.failed();
        }
    }

    private void later(Duration time) {
        now.addAndGet(time.toMillis());
    }

    @Test
    @DisplayName("lets calls through until the failures in a row reach the threshold")
    void opensAtTheThreshold() {
        assertThat(breaker.allows()).isTrue();
        fail(2);
        assertThat(breaker.allows()).isTrue();
        fail(1);
        assertThat(breaker.allows()).isFalse();
    }

    @Test
    @DisplayName("a success in between starts the count again")
    void successResets() {
        fail(2);
        breaker.succeeded();
        fail(2);

        assertThat(breaker.allows()).isTrue();
    }

    @Test
    @DisplayName("stays open for the cooldown, then lets a trial through")
    void cooldown() {
        fail(3);
        later(COOLDOWN.minusSeconds(1));
        assertThat(breaker.allows()).isFalse();

        later(Duration.ofSeconds(1));
        assertThat(breaker.allows()).isTrue();
    }

    @Test
    @DisplayName("a trial that succeeds closes it")
    void trialSucceeds() {
        fail(3);
        later(COOLDOWN);
        breaker.succeeded();

        assertThat(breaker.allows()).isTrue();
        fail(2);
        assertThat(breaker.allows()).isTrue();
    }

    @Test
    @DisplayName("a trial that fails opens it again, for a whole new cooldown")
    void trialFails() {
        fail(3);
        later(COOLDOWN);
        assertThat(breaker.allows()).isTrue();

        breaker.failed();

        assertThat(breaker.allows()).isFalse();
        later(COOLDOWN.minusSeconds(1));
        assertThat(breaker.allows()).isFalse();
        later(Duration.ofSeconds(1));
        assertThat(breaker.allows()).isTrue();
    }
}
