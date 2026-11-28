package com.wego.service;

import com.wego.entity.User;
import com.wego.exception.ListenerGoneException;
import com.wego.repository.UserRepository;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tells the open pages of a trip that something in it was changed (ADR-008).
 *
 * Pages subscribe per trip. A change is passed on to every page of that trip except the
 * one that made it; it is sent from this hub's own threads, never from the thread that
 * made the change. Every 25 seconds each page is sent a line that means nothing, so that
 * connections that are gone are found and the proxies in between keep the others open.
 *
 * Each trip has a position: a counter of its changes since this server started, with a
 * mark for this start in front. A page is rendered with the position of that moment and
 * is told the current one when it connects; when the two differ it missed something and
 * fetches again. After a restart every position differs, so every page catches up once.
 *
 * Everything is held in memory, in this one process: with more than one instance of the
 * application, pages connected to one would not hear about changes made through another
 * (the ADR says what would have to change).
 *
 * @contract
 *   - invariant: a listener that throws ListenerGoneException is dropped and not called again
 *   - invariant: at most LISTENERS_PER_USER listeners per user at a time
 *   - calledBy: TripEventsController (subscribe), TripChangeRelay (publish),
 *               LiveUpdatesAdvice (position)
 */
@Slf4j
@Service
public class TripEventHub {

    /**
     * Open pages one person can have listening at a time. Under what a browser allows to
     * one site over HTTP/1.1 (six connections), so that listening pages alone never take
     * all of them and leave the site unable to load anything else.
     */
    public static final int LISTENERS_PER_USER = 4;

    static final long BEAT_SECONDS = 25;

    private final Executor sender;
    private final UserRepository userRepository;

    /** Different for every start of the server. */
    private final String start = Long.toString(ThreadLocalRandom.current().nextLong(Long.MAX_VALUE), 36);
    private final ConcurrentHashMap<UUID, AtomicLong> changes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Set<Subscription>> byTrip = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Integer> perUser = new ConcurrentHashMap<>();
    private ScheduledExecutorService clock;

    public TripEventHub(@Qualifier("tripEventExecutor") Executor sender, UserRepository userRepository) {
        this.sender = sender;
        this.userRepository = userRepository;
    }

    /** One page's place among the listeners. Given back to {@link #unsubscribe}. */
    public static final class Subscription {
        private final UUID tripId;
        private final UUID userId;
        private final String tab;
        private final TripListener listener;
        private final AtomicBoolean over = new AtomicBoolean();

        private Subscription(UUID tripId, UUID userId, String tab, TripListener listener) {
            this.tripId = tripId;
            this.userId = userId;
            this.tab = tab;
            this.listener = listener;
        }
    }

    @PostConstruct
    void startClock() {
        clock = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "trip-events-clock");
            thread.setDaemon(true);
            return thread;
        });
        clock.scheduleWithFixedDelay(this::beatLater, BEAT_SECONDS, BEAT_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Ends every connection, so that shutting down does not wait for them; the pages
     * connect again to whatever answers next.
     */
    @PreDestroy
    void stop() {
        if (clock != null) {
            clock.shutdownNow();
        }
        for (Set<Subscription> listeners : byTrip.values()) {
            for (Subscription subscription : listeners) {
                unsubscribe(subscription);
                subscription.listener.close();
            }
        }
    }

    /**
     * @contract
     *   - pre: tripId != null
     *   - post: the same text for as long as nothing in the trip changes and the server
     *           keeps running; a different one after any change
     */
    public String position(UUID tripId) {
        AtomicLong count = changes.get(tripId);
        return start + "-" + (count == null ? 0 : count.get());
    }

    /**
     * Adds a page to the listeners of a trip.
     *
     * @contract
     *   - pre: the caller has checked that the user may see the trip
     *   - pre: tripId, userId, listener != null; tab may be null (a page that sent none)
     *   - post: empty when the user already has LISTENERS_PER_USER listeners; nothing was added
     *   - post: otherwise the listener hears every later change of the trip that was not
     *           made from its own tab, until unsubscribe or until it is gone
     */
    public Optional<Subscription> subscribe(UUID tripId, UUID userId, String tab, TripListener listener) {
        boolean[] admitted = {false};
        perUser.compute(userId, (id, have) -> {
            int count = have == null ? 0 : have;
            if (count >= LISTENERS_PER_USER) {
                return have;
            }
            admitted[0] = true;
            return count + 1;
        });
        if (!admitted[0]) {
            return Optional.empty();
        }
        Subscription subscription = new Subscription(tripId, userId, tab, listener);
        byTrip.compute(tripId, (id, listeners) -> {
            Set<Subscription> set = listeners == null ? ConcurrentHashMap.newKeySet() : listeners;
            set.add(subscription);
            return set;
        });
        return Optional.of(subscription);
    }

    /**
     * @contract
     *   - post: the listener is not called again; calling this twice is harmless
     */
    public void unsubscribe(Subscription subscription) {
        if (!subscription.over.compareAndSet(false, true)) {
            return;
        }
        byTrip.computeIfPresent(subscription.tripId, (id, listeners) -> {
            listeners.remove(subscription);
            return listeners.isEmpty() ? null : listeners;
        });
        perUser.computeIfPresent(subscription.userId, (id, have) -> have <= 1 ? null : have - 1);
    }

    /**
     * Passes a change on to the trip's open pages.
     *
     * @contract
     *   - pre: the change is committed
     *   - fromTab: the tab that made the change (it has the result already), or null
     *   - post: the trip's position has moved on, whether or not anyone is listening
     *   - post: returns at once; the listeners are told from the hub's threads
     *   - post: never throws
     */
    public void publish(TripChanged change, String fromTab) {
        long count = changes.computeIfAbsent(change.tripId(), id -> new AtomicLong()).incrementAndGet();
        if (!byTrip.containsKey(change.tripId())) {
            return;
        }
        String position = start + "-" + count;
        try {
            sender.execute(() -> deliver(change, fromTab, position));
        } catch (RejectedExecutionException e) {
            // The pages find out when they next connect: their position is behind
            log.warn("A change of trip {} was not passed on: the sender is full", change.tripId());
        }
    }

    private void deliver(TripChanged change, String fromTab, String position) {
        Set<Subscription> listeners = byTrip.get(change.tripId());
        if (listeners == null) {
            return;
        }
        String by = nameOf(change.actorId());
        for (Subscription subscription : listeners) {
            if (fromTab != null && fromTab.equals(subscription.tab)) {
                continue;
            }
            tell(subscription, () -> subscription.listener.changed(change.area().key(), by, position));
        }
    }

    private void beatLater() {
        try {
            sender.execute(this::beat);
        } catch (RejectedExecutionException e) {
            log.debug("A beat was skipped: the sender is full");
        }
    }

    /** Sends every listener the line that means nothing, and drops the ones that are gone. */
    void beat() {
        for (Set<Subscription> listeners : byTrip.values()) {
            for (Subscription subscription : listeners) {
                tell(subscription, subscription.listener::beat);
            }
        }
    }

    private void tell(Subscription subscription, Runnable what) {
        try {
            what.run();
        } catch (ListenerGoneException e) {
            unsubscribe(subscription);
        } catch (RuntimeException e) {
            log.warn("A listener of trip {} failed and was dropped: {}", subscription.tripId, e.toString());
            unsubscribe(subscription);
        }
    }

    private String nameOf(UUID userId) {
        if (userId == null) {
            return "";
        }
        try {
            return userRepository.findById(userId).map(User::getNickname).orElse("");
        } catch (RuntimeException e) {
            log.debug("The name of who changed a trip could not be read: {}", e.toString());
            return "";
        }
    }

    /** How many pages are listening to a trip. */
    public int listening(UUID tripId) {
        Set<Subscription> listeners = byTrip.get(tripId);
        return listeners == null ? 0 : listeners.size();
    }
}
