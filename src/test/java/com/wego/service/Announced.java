package com.wego.service;

import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.UUID;
import com.wego.events.TripChanged;
import com.wego.events.TripArea;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * For the service tests: what a write announced to the pages that are open on the trip
 * (TripChanged, passed on by TripChangeRelay after the commit).
 */
final class Announced {

    private Announced() {
    }

    /**
     * @contract
     *   - post: fails unless exactly these parts of this trip were announced, each once,
     *           each with the person who made the change
     */
    static void changed(ApplicationEventPublisher events, UUID tripId, TripArea... areas) {
        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        verify(events, atLeastOnce()).publishEvent(published.capture());
        List<TripChanged> changes = published.getAllValues().stream()
                .filter(TripChanged.class::isInstance).map(TripChanged.class::cast).toList();
        assertThat(changes).extracting(TripChanged::area).containsExactlyInAnyOrder(areas);
        assertThat(changes).allSatisfy(change -> {
            assertThat(change.tripId()).isEqualTo(tripId);
            assertThat(change.actorId()).as("who made the change").isNotNull();
        });
    }

    /** A write that was refused, or failed, announces nothing. */
    static void nothing(ApplicationEventPublisher events) {
        verifyNoInteractions(events);
    }
}
