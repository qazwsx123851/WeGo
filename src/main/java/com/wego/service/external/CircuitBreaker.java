package com.wego.service.external;

import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Stops asking a service that keeps failing, for a while.
 *
 * <ul>
 *   <li>Closed: calls go through. Failures in a row are counted; at the threshold it opens.</li>
 *   <li>Open: no call goes through until the cooldown has passed.</li>
 *   <li>After the cooldown: calls go through again as a trial. A success closes it; a
 *       failure opens it again for another cooldown.</li>
 * </ul>
 *
 * One per service, shared by the threads that call it.
 *
 * @contract
 *   - invariant: a call that got an answer — also "there is no such thing" — is a success;
 *                only the service not answering properly is a failure. The caller decides
 *                which is which.
 */
@Slf4j
final class CircuitBreaker {

    private final String service;
    private final IntSupplier threshold;
    private final Supplier<Duration> cooldown;
    private final LongSupplier clock;

    private int failuresInARow;
    /** When it opened, in the clock's milliseconds; 0 while closed. */
    private long openedAt;

    /**
     * @contract
     *   - pre: threshold gives a number above zero, cooldown a duration; both are asked
     *          each time, so a setting changed while running takes effect
     */
    CircuitBreaker(String service, IntSupplier threshold, Supplier<Duration> cooldown) {
        this(service, threshold, cooldown, System::currentTimeMillis);
    }

    CircuitBreaker(String service, IntSupplier threshold, Supplier<Duration> cooldown, LongSupplier clock) {
        this.service = service;
        this.threshold = threshold;
        this.cooldown = cooldown;
        this.clock = clock;
    }

    /**
     * @contract
     *   - post: false only while open and the cooldown has not passed
     */
    synchronized boolean allows() {
        if (openedAt == 0) {
            return true;
        }
        boolean cooledDown = clock.getAsLong() - openedAt >= cooldown.get().toMillis();
        if (!cooledDown) {
            log.warn("{}: circuit breaker is open, call refused", service);
        }
        return cooledDown;
    }

    /**
     * @contract
     *   - post: closed, with no failures counted
     */
    synchronized void succeeded() {
        failuresInARow = 0;
        openedAt = 0;
    }

    /**
     * @contract
     *   - post: one more failure counted; at the threshold it is open from now — also when
     *           it was open before (a trial after the cooldown that failed)
     */
    synchronized void failed() {
        failuresInARow++;
        if (failuresInARow >= threshold.getAsInt()) {
            if (openedAt == 0) {
                log.warn("{}: circuit breaker opened after {} failures in a row", service, failuresInARow);
            }
            openedAt = clock.getAsLong();
        }
    }
}
