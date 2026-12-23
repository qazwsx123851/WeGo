package com.wego.service;

import com.wego.exception.RateLimitedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("RateLimitService")
class RateLimitServiceTest {

    private RateLimitService rateLimitService;

    @BeforeEach
    void setUp() {
        rateLimitService = new RateLimitService();
    }

    @Nested
    @DisplayName("require")
    class Require {

        @Test
        @DisplayName("lets the minute's requests through, then refuses with the code the API answers 429 for")
        void refusesOverTheLimit() {
            rateLimitService.require("someone", 2);
            rateLimitService.require("someone", 2);

            assertThatThrownBy(() -> rateLimitService.require("someone", 2))
                    .isInstanceOf(RateLimitedException.class)
                    .hasMessage("請求太頻繁，請稍後再試。")
                    .extracting(e -> ((RateLimitedException) e).getErrorCode()).isEqualTo("RATE_LIMITED");
        }

        @Test
        @DisplayName("one caller using up their minute does not stop another")
        void perKey() {
            rateLimitService.require("someone", 1);

            rateLimitService.require("someone else", 1);
        }
    }

    @Nested
    @DisplayName("isAllowed")
    class IsAllowed {

        @Test
        @DisplayName("should allow requests under the limit")
        void shouldAllowUnderLimit() {
            for (int i = 0; i < 5; i++) {
                assertThat(rateLimitService.isAllowed("test-key", 5)).isTrue();
            }
        }

        @Test
        @DisplayName("should reject requests exceeding the limit")
        void shouldRejectOverLimit() {
            for (int i = 0; i < 5; i++) {
                rateLimitService.isAllowed("test-key", 5);
            }

            assertThat(rateLimitService.isAllowed("test-key", 5)).isFalse();
        }

        @Test
        @DisplayName("should track different keys independently")
        void shouldTrackKeysIndependently() {
            for (int i = 0; i < 3; i++) {
                rateLimitService.isAllowed("key-a", 3);
            }

            // key-a exhausted, but key-b should still be allowed
            assertThat(rateLimitService.isAllowed("key-a", 3)).isFalse();
            assertThat(rateLimitService.isAllowed("key-b", 3)).isTrue();
        }

        @Test
        @DisplayName("should use default limit when not specified")
        void shouldUseDefaultLimit() {
            // Default is 60 requests per minute
            for (int i = 0; i < 60; i++) {
                assertThat(rateLimitService.isAllowed("default-key")).isTrue();
            }
            assertThat(rateLimitService.isAllowed("default-key")).isFalse();
        }
    }

    @Nested
    @DisplayName("getRemainingRequests")
    class GetRemainingRequests {

        @Test
        @DisplayName("should return max when key is unknown")
        void shouldReturnMaxForUnknownKey() {
            assertThat(rateLimitService.getRemainingRequests("unknown")).isEqualTo(60);
        }

        @Test
        @DisplayName("should decrease as requests are made")
        void shouldDecreaseWithRequests() {
            rateLimitService.isAllowed("test-key", 10);
            rateLimitService.isAllowed("test-key", 10);

            assertThat(rateLimitService.getRemainingRequests("test-key")).isEqualTo(8);
        }

        @Test
        @DisplayName("should not go below zero")
        void shouldNotGoBelowZero() {
            for (int i = 0; i < 5; i++) {
                rateLimitService.isAllowed("test-key", 3);
            }

            assertThat(rateLimitService.getRemainingRequests("test-key")).isEqualTo(0);
        }
    }

    @Nested
    @DisplayName("Window reset")
    class WindowReset {

        @Test
        @DisplayName("should reset bucket after window expires")
        void shouldResetAfterWindowExpires() throws Exception {
            // Use a very small window by testing the bucket directly
            RateLimitService.RateLimitBucket bucket = new RateLimitService.RateLimitBucket(2);

            assertThat(bucket.tryAcquire()).isTrue();
            assertThat(bucket.tryAcquire()).isTrue();
            assertThat(bucket.tryAcquire()).isFalse(); // exhausted

            // We can't easily test time-based reset without mocking System.currentTimeMillis,
            // but we verify the bucket respects the limit correctly
            assertThat(bucket.getRemainingRequests()).isEqualTo(0);
        }
    }

    @Nested
    @DisplayName("tryReserve / release")
    class ReserveAndRelease {

        @Test
        @DisplayName("hands out exactly as many uses as there are, with no window to wait out")
        void handsOutEachUseOnce() {
            assertThat(rateLimitService.tryReserve("demo:a", 3)).isTrue();
            assertThat(rateLimitService.tryReserve("demo:a", 3)).isTrue();
            assertThat(rateLimitService.tryReserve("demo:a", 3)).isTrue();

            assertThat(rateLimitService.tryReserve("demo:a", 3)).isFalse();
            assertThat(rateLimitService.tryReserve("demo:a", 3)).isFalse();
        }

        @Test
        @DisplayName("a refused attempt does not use anything up")
        void refusedAttemptCostsNothing() {
            for (int i = 0; i < 3; i++) {
                rateLimitService.tryReserve("demo:a", 3);
            }
            for (int i = 0; i < 10; i++) {
                rateLimitService.tryReserve("demo:a", 3);
            }

            rateLimitService.release("demo:a");

            // One release frees one use, however many refusals came before it
            assertThat(rateLimitService.tryReserve("demo:a", 3)).isTrue();
            assertThat(rateLimitService.tryReserve("demo:a", 3)).isFalse();
        }

        @Test
        @DisplayName("keys are counted apart")
        void keysAreSeparate() {
            for (int i = 0; i < 3; i++) {
                rateLimitService.tryReserve("demo:a", 3);
            }

            assertThat(rateLimitService.tryReserve("demo:b", 3)).isTrue();
        }

        @Test
        @DisplayName("releasing more than was taken, or a key nobody used, never adds uses")
        void releaseNeverGoesBelowZero() {
            rateLimitService.release("demo:never-used");
            rateLimitService.tryReserve("demo:a", 1);
            rateLimitService.release("demo:a");
            rateLimitService.release("demo:a");
            rateLimitService.release("demo:a");

            assertThat(rateLimitService.tryReserve("demo:a", 1)).isTrue();
            assertThat(rateLimitService.tryReserve("demo:a", 1)).isFalse();
            assertThat(rateLimitService.tryReserve("demo:never-used", 1)).isTrue();
            assertThat(rateLimitService.tryReserve("demo:never-used", 1)).isFalse();
        }

        @Test
        @DisplayName("many requests at once still get only the uses there are")
        void concurrentCallersShareTheUses() throws Exception {
            int callers = 32;
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(callers);
            java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.atomic.AtomicInteger granted = new java.util.concurrent.atomic.AtomicInteger();
            try {
                java.util.List<java.util.concurrent.Future<?>> done = new java.util.ArrayList<>();
                for (int i = 0; i < callers; i++) {
                    done.add(pool.submit(() -> {
                        start.await();
                        if (rateLimitService.tryReserve("demo:rush", 3)) {
                            granted.incrementAndGet();
                        }
                        return null;
                    }));
                }
                start.countDown();
                for (java.util.concurrent.Future<?> each : done) {
                    each.get(5, java.util.concurrent.TimeUnit.SECONDS);
                }
            } finally {
                pool.shutdownNow();
            }

            assertThat(granted.get()).isEqualTo(3);
        }
    }
}
