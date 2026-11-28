package com.wego.controller.web;

import com.wego.config.FeatureFlags;
import com.wego.service.TripEventHub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * @contract
 *   - tests: LiveUpdatesAdvice — which pages are told where to listen
 */
@DisplayName("LiveUpdatesAdvice")
class LiveUpdatesAdviceTest {

    private static final FeatureFlags ON = new FeatureFlags(true, true, true);
    private static final FeatureFlags OFF = new FeatureFlags(false, true, true);

    private TripEventHub hub;
    private ObjectProvider<TripEventHub> provider;
    private UUID tripId;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        hub = mock(TripEventHub.class);
        provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(hub);
        tripId = UUID.randomUUID();
        when(hub.position(tripId)).thenReturn("k3f9-12");
    }

    private static Model modelOf(LiveUpdatesAdvice advice, String method, String path) {
        Model model = new ExtendedModelMap();
        advice.livePosition(new MockHttpServletRequest(method, path), model);
        return model;
    }

    @Test
    @DisplayName("a trip's pages are told the trip's events and where the trip stands")
    void tripPages() {
        LiveUpdatesAdvice advice = new LiveUpdatesAdvice(provider, ON);

        for (String rest : new String[] {"", "/activities", "/todos/new", "/expenses/" + UUID.randomUUID() + "/edit"}) {
            Model model = modelOf(advice, "GET", "/trips/" + tripId + rest);

            assertThat(model.getAttribute("liveEvents")).isEqualTo("/trips/" + tripId + "/events");
            assertThat(model.getAttribute("liveAt")).isEqualTo("k3f9-12");
        }
    }

    @Test
    @DisplayName("the address is read without the application's own prefix")
    void contextPath() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/app/trips/" + tripId + "/todos");
        request.setContextPath("/app");

        assertThat(LiveUpdatesAdvice.tripOf(request)).isEqualTo(tripId);
    }

    @Test
    @DisplayName("pages that are not a trip's are told nothing: the list of trips, the sample trip, the profile, an address that is no id")
    void otherPages() {
        LiveUpdatesAdvice advice = new LiveUpdatesAdvice(provider, ON);

        for (String path : new String[] {"/trips", "/trips/new", "/demo/trip/activities", "/profile", "/expenses",
                "/trips/not-an-id/todos", "/trips/zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz/todos"}) {
            assertThat(modelOf(advice, "GET", path).asMap()).as(path).isEmpty();
        }
    }

    @Test
    @DisplayName("a request that changes something is told nothing: its answer is a part of a page or a redirect")
    void writes() {
        LiveUpdatesAdvice advice = new LiveUpdatesAdvice(provider, ON);

        assertThat(modelOf(advice, "POST", "/trips/" + tripId + "/todos").asMap()).isEmpty();
    }

    @Test
    @DisplayName("with live updates turned off no page is told to listen")
    void turnedOff() {
        LiveUpdatesAdvice advice = new LiveUpdatesAdvice(provider, OFF);

        assertThat(modelOf(advice, "GET", "/trips/" + tripId + "/todos").asMap()).isEmpty();
    }

    @Test
    @DisplayName("without a hub (a test of one controller) no page is told to listen")
    void noHub() {
        when(provider.getIfAvailable()).thenReturn(null);
        LiveUpdatesAdvice advice = new LiveUpdatesAdvice(provider, ON);

        assertThat(modelOf(advice, "GET", "/trips/" + tripId + "/todos").asMap()).isEmpty();
    }
}
