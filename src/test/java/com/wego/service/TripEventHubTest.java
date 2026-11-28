package com.wego.service;

import com.wego.entity.User;
import com.wego.exception.ListenerGoneException;
import com.wego.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * @contract
 *   - tests: TripEventHub — who is told about a change, who is not, what a position is,
 *            and what happens to listeners that are gone
 */
@DisplayName("TripEventHub")
class TripEventHubTest {

    /** Remembers what it was told. */
    private static class Page implements TripListener {
        final List<String> heard = new ArrayList<>();
        boolean gone;
        boolean broken;
        boolean closed;

        @Override
        public void changed(String area, String by, String position) {
            check();
            heard.add(area + " by " + by + " at " + position);
        }

        @Override
        public void beat() {
            check();
            heard.add("beat");
        }

        @Override
        public void close() {
            closed = true;
        }

        private void check() {
            if (gone) {
                throw new ListenerGoneException();
            }
            if (broken) {
                throw new IllegalStateException("broken");
            }
        }
    }

    private UserRepository users;
    private TripEventHub hub;
    private UUID trip;
    private UUID mika;
    private UUID daiki;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        hub = new TripEventHub(Runnable::run, users);
        trip = UUID.randomUUID();
        mika = UUID.randomUUID();
        daiki = UUID.randomUUID();
        when(users.findById(mika)).thenReturn(Optional.of(User.builder().id(mika).nickname("美香").build()));
        when(users.findById(daiki)).thenReturn(Optional.of(User.builder().id(daiki).nickname("大輝").build()));
    }

    private Page listen(UUID tripId, UUID userId, String tab) {
        Page page = new Page();
        assertThat(hub.subscribe(tripId, userId, tab, page)).isPresent();
        return page;
    }

    @Nested
    @DisplayName("a change")
    class Change {

        @Test
        @DisplayName("is told to every page of the trip: the part, who, and the trip's new position")
        void told() {
            Page first = listen(trip, daiki, "tab-daiki-1");
            Page second = listen(trip, daiki, null);

            hub.publish(new TripChanged(trip, TripArea.ROUTE, mika), "tab-of-mika");

            String expected = "route by 美香 at " + hub.position(trip);
            assertThat(first.heard).containsExactly(expected);
            assertThat(second.heard).containsExactly(expected);
        }

        @Test
        @DisplayName("is not told to the tab that made it, and is told to the same person's other tabs")
        void notEchoed() {
            Page author = listen(trip, mika, "tab-of-mika");
            Page other = listen(trip, mika, "tab-of-mika-2");

            hub.publish(new TripChanged(trip, TripArea.TODOS, mika), "tab-of-mika");

            assertThat(author.heard).isEmpty();
            assertThat(other.heard).hasSize(1);
        }

        @Test
        @DisplayName("made without a tab (a plain form, the API) is told to everyone, pages without a tab included")
        void noTab() {
            Page named = listen(trip, mika, "tab-of-mika");
            Page unnamed = listen(trip, mika, null);

            hub.publish(new TripChanged(trip, TripArea.EXPENSES, mika), null);

            assertThat(named.heard).hasSize(1);
            assertThat(unnamed.heard).hasSize(1);
        }

        @Test
        @DisplayName("of another trip is not told")
        void otherTrip() {
            Page page = listen(trip, daiki, "tab-daiki-1");

            hub.publish(new TripChanged(UUID.randomUUID(), TripArea.ROUTE, mika), null);

            assertThat(page.heard).isEmpty();
        }

        @Test
        @DisplayName("by nobody in particular, or by someone who cannot be found, has no name; the name is not looked up when nobody listens")
        void names() {
            hub.publish(new TripChanged(trip, TripArea.ROUTE, mika), null);
            verify(users, never()).findById(any());

            Page page = listen(trip, daiki, null);
            UUID stranger = UUID.randomUUID();
            when(users.findById(stranger)).thenReturn(Optional.empty());
            UUID unreadable = UUID.randomUUID();
            when(users.findById(unreadable)).thenThrow(new IllegalStateException("database is away"));

            hub.publish(new TripChanged(trip, TripArea.ROUTE, null), null);
            hub.publish(new TripChanged(trip, TripArea.ROUTE, stranger), null);
            hub.publish(new TripChanged(trip, TripArea.ROUTE, unreadable), null);

            assertThat(page.heard).hasSize(3).allMatch(line -> line.startsWith("route by  at "));
        }

        @Test
        @DisplayName("that cannot be handed to the sender is dropped without failing the write")
        void senderFull() {
            Executor full = task -> {
                throw new RejectedExecutionException("full");
            };
            TripEventHub busy = new TripEventHub(full, users);
            Page page = new Page();
            busy.subscribe(trip, daiki, null, page);
            String before = busy.position(trip);

            assertThatCode(() -> busy.publish(new TripChanged(trip, TripArea.ROUTE, mika), null)).doesNotThrowAnyException();

            assertThat(page.heard).isEmpty();
            assertThat(busy.position(trip)).as("the page finds out when it connects again").isNotEqualTo(before);
        }
    }

    @Nested
    @DisplayName("a trip's position")
    class Position {

        @Test
        @DisplayName("stays the same while nothing changes and moves with every change, listened to or not")
        void moves() {
            String start = hub.position(trip);
            assertThat(hub.position(trip)).isEqualTo(start);

            hub.publish(new TripChanged(trip, TripArea.DOCUMENTS, mika), null);
            String afterOne = hub.position(trip);
            hub.publish(new TripChanged(trip, TripArea.DOCUMENTS, mika), null);

            assertThat(afterOne).isNotEqualTo(start);
            assertThat(hub.position(trip)).isNotEqualTo(afterOne);
        }

        @Test
        @DisplayName("belongs to its trip: another trip's changes do not move it")
        void perTrip() {
            String start = hub.position(trip);

            hub.publish(new TripChanged(UUID.randomUUID(), TripArea.ROUTE, mika), null);

            assertThat(hub.position(trip)).isEqualTo(start);
        }

        @Test
        @DisplayName("is different after the server started again, even with the same number of changes")
        void perStart() {
            TripEventHub restarted = new TripEventHub(Runnable::run, users);

            assertThat(restarted.position(trip)).isNotEqualTo(hub.position(trip));
        }
    }

    @Nested
    @DisplayName("a listener")
    class Listener {

        @Test
        @DisplayName("that is gone is dropped when it is next told something, and not called again")
        void gone() {
            Page left = listen(trip, daiki, null);
            Page stays = listen(trip, daiki, null);
            left.gone = true;

            hub.publish(new TripChanged(trip, TripArea.ROUTE, mika), null);
            assertThat(hub.listening(trip)).isEqualTo(1);

            left.gone = false;
            hub.publish(new TripChanged(trip, TripArea.ROUTE, mika), null);
            assertThat(left.heard).isEmpty();
            assertThat(stays.heard).hasSize(2);
        }

        @Test
        @DisplayName("that fails in any other way is dropped too, and the others are still told")
        void broken() {
            Page breaks = listen(trip, daiki, null);
            Page stays = listen(trip, mika, null);
            breaks.broken = true;

            hub.publish(new TripChanged(trip, TripArea.ROUTE, mika), null);

            assertThat(hub.listening(trip)).isEqualTo(1);
            assertThat(stays.heard).hasSize(1);
        }

        @Test
        @DisplayName("is sent a beat, which is how one that left without a word is found")
        void beat() {
            Page here = listen(trip, daiki, null);
            Page left = listen(UUID.randomUUID(), mika, null);
            left.gone = true;

            hub.beat();

            assertThat(here.heard).containsExactly("beat");
            assertThat(hub.listening(trip)).isEqualTo(1);
            hub.beat();
            assertThat(left.heard).isEmpty();
        }

        @Test
        @DisplayName("that unsubscribed hears nothing more; unsubscribing twice is harmless")
        void unsubscribe() {
            Page page = new Page();
            TripEventHub.Subscription subscription = hub.subscribe(trip, daiki, null, page).orElseThrow();

            hub.unsubscribe(subscription);
            hub.unsubscribe(subscription);
            hub.publish(new TripChanged(trip, TripArea.ROUTE, mika), null);

            assertThat(page.heard).isEmpty();
            assertThat(hub.listening(trip)).isZero();
        }

        @Test
        @DisplayName("is refused when its user already has as many as one person may; a place comes free when one ends")
        void perUser() {
            List<TripEventHub.Subscription> held = new ArrayList<>();
            for (int i = 0; i < TripEventHub.LISTENERS_PER_USER; i++) {
                held.add(hub.subscribe(trip, daiki, "tab-" + i, new Page()).orElseThrow());
            }

            assertThat(hub.subscribe(trip, daiki, "one-too-many", new Page())).isEmpty();
            assertThat(hub.subscribe(UUID.randomUUID(), daiki, "another-trip", new Page()))
                    .as("the limit is per person, not per trip").isEmpty();
            assertThat(hub.subscribe(trip, mika, "someone-else", new Page())).isPresent();
            assertThat(hub.listening(trip)).isEqualTo(TripEventHub.LISTENERS_PER_USER + 1);

            hub.unsubscribe(held.get(0));
            assertThat(hub.subscribe(trip, daiki, "now-there-is-room", new Page())).isPresent();
        }

        @Test
        @DisplayName("is closed when the server stops, and nobody is left listening")
        void stop() {
            Page first = listen(trip, daiki, null);
            Page second = listen(UUID.randomUUID(), mika, null);

            hub.stop();

            assertThat(first.closed).isTrue();
            assertThat(second.closed).isTrue();
            assertThat(hub.listening(trip)).isZero();
        }
    }

    @Test
    @DisplayName("a change needs its trip and its area")
    void changeNeedsBoth() {
        assertThatCode(() -> new TripChanged(null, TripArea.ROUTE, mika)).isInstanceOf(IllegalArgumentException.class);
        assertThatCode(() -> new TripChanged(trip, null, mika)).isInstanceOf(IllegalArgumentException.class);
        assertThatCode(() -> new TripChanged(trip, TripArea.TRIP, null)).doesNotThrowAnyException();
    }
}
