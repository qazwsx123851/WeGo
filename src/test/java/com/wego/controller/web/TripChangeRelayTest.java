package com.wego.controller.web;

import com.wego.service.TripArea;
import com.wego.service.TripChanged;
import com.wego.service.TripEventHub;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * @contract
 *   - tests: TripChangeRelay — which tab a change is said to come from, and that it never
 *            fails the write it follows. That it runs after the commit, and not after a
 *            rollback, is LiveUpdatesIntegrationTest's.
 */
@DisplayName("TripChangeRelay")
class TripChangeRelayTest {

    private TripEventHub hub;
    private TripChangeRelay relay;
    private TripChanged change;

    @BeforeEach
    void setUp() {
        hub = mock(TripEventHub.class);
        relay = new TripChangeRelay(hub);
        change = new TripChanged(UUID.randomUUID(), TripArea.TODOS, UUID.randomUUID());
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void handling(String tab) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (tab != null) {
            request.addHeader(TripEventsController.TAB_HEADER, tab);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    @DisplayName("a change made by a request that names its tab is passed on with that tab")
    void withTab() {
        handling("0123456789abcdef");

        relay.onTripChanged(change);

        verify(hub).publish(change, "0123456789abcdef");
    }

    @Test
    @DisplayName("a request without a tab, or with something that is not a tab's name, passes none on")
    void withoutTab() {
        handling(null);
        relay.onTripChanged(change);
        handling("not a tab");
        relay.onTripChanged(change);

        verify(hub, org.mockito.Mockito.times(2)).publish(change, null);
    }

    @Test
    @DisplayName("a change made outside any request (a background task) is passed on without a tab")
    void noRequest() {
        relay.onTripChanged(change);

        verify(hub).publish(change, null);
    }

    @Test
    @DisplayName("a hub that fails does not fail the write")
    void hubFails() {
        doThrow(new IllegalStateException("hub is broken")).when(hub).publish(any(), any());

        assertThatCode(() -> relay.onTripChanged(change)).doesNotThrowAnyException();
    }
}
