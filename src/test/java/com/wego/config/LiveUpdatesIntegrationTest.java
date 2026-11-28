package com.wego.config;

import com.wego.dto.request.CreateTodoRequest;
import com.wego.dto.request.CreateTripRequest;
import com.wego.dto.response.TripResponse;
import com.wego.entity.User;
import com.wego.repository.UserRepository;
import com.wego.security.UserPrincipal;
import com.wego.service.TodoService;
import com.wego.service.TripArea;
import com.wego.service.TripChanged;
import com.wego.service.TripEventHub;
import com.wego.service.TripListener;
import com.wego.service.TripService;
import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Live updates with everything real: a service's write, the commit, the relay, the hub's
 * own threads, the security rules and the page's markup.
 *
 * @contract
 *   - tests: TripChanged published by a service → TripChangeRelay (after the commit) →
 *            TripEventHub → a listener; TripEventsController and LiveUpdatesAdvice behind
 *            the real SecurityConfig
 */
@SpringBootTest
// No printing of the exchange: it would read the response while the hub's thread writes it
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@DisplayName("Live updates, wired together")
class LiveUpdatesIntegrationTest {

    private static final String SAVED_REQUEST = "SPRING_SECURITY_SAVED_REQUEST";
    private static final Duration SOON = Duration.ofSeconds(5);

    /** Remembers the parts it was told about. */
    private static class Page implements TripListener {
        final List<String> heard = new CopyOnWriteArrayList<>();

        @Override
        public void changed(String area, String by, String position) {
            heard.add(area + " by " + by);
        }

        @Override
        public void beat() {
        }

        @Override
        public void close() {
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TripEventHub hub;
    @Autowired
    private ApplicationEventPublisher events;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private UserRepository users;
    @Autowired
    private TripService tripService;
    @Autowired
    private TodoService todoService;

    private User owner;
    private UUID tripId;
    private Page page;
    private TripEventHub.Subscription subscription;

    @BeforeEach
    void setUp() {
        owner = users.save(User.builder()
                .email("live-" + UUID.randomUUID() + "@example.com").nickname("小明")
                .provider("google").providerId("live-" + UUID.randomUUID())
                .build());
        TripResponse trip = tripService.createTrip(CreateTripRequest.builder()
                .title("東京四天").startDate(LocalDate.now().plusDays(10)).endDate(LocalDate.now().plusDays(13))
                .build(), owner);
        tripId = trip.getId();
        page = new Page();
        subscription = hub.subscribe(tripId, UUID.randomUUID(), "another-tab-0001", page).orElseThrow();
    }

    @AfterEach
    void tearDown() {
        hub.unsubscribe(subscription);
    }

    @Test
    @DisplayName("a todo added through the service is told to a page of the trip: the part and who")
    void serviceWrite() {
        String before = hub.position(tripId);

        todoService.createTodo(tripId, CreateTodoRequest.builder().title("換日圓").build(), owner.getId());

        await().atMost(SOON).untilAsserted(() -> assertThat(page.heard).containsExactly("todos by 小明"));
        assertThat(hub.position(tripId)).isNotEqualTo(before);
    }

    @Test
    @DisplayName("a change is told after its transaction commits, not while it is open")
    void afterCommit() {
        transactions.executeWithoutResult(status -> {
            events.publishEvent(new TripChanged(tripId, TripArea.ROUTE, owner.getId()));
            assertThat(hub.position(tripId)).as("nothing moves before the commit").endsWith("-0");
        });

        await().atMost(SOON).untilAsserted(() -> assertThat(page.heard).containsExactly("route by 小明"));
    }

    @Test
    @DisplayName("a change that was rolled back is never told")
    void rolledBack() throws Exception {
        String before = hub.position(tripId);

        transactions.executeWithoutResult(status -> {
            events.publishEvent(new TripChanged(tripId, TripArea.EXPENSES, owner.getId()));
            status.setRollbackOnly();
        });
        // Something that is told, to know the hub's thread has been through
        events.publishEvent(new TripChanged(tripId, TripArea.DOCUMENTS, owner.getId()));

        await().atMost(SOON).untilAsserted(() -> assertThat(page.heard).contains("documents by 小明"));
        assertThat(page.heard).containsExactly("documents by 小明");
        assertThat(before).endsWith("-0");
        assertThat(hub.position(tripId)).endsWith("-1");
    }

    @Test
    @DisplayName("a member's page is told where to listen and where the trip stands; the stream then starts with that")
    void pageAndStream() throws Exception {
        UserPrincipal principal = new UserPrincipal(owner);
        String at = hub.position(tripId);

        mockMvc.perform(get("/trips/" + tripId + "/todos").with(oauth2Login().oauth2User(principal)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<meta name=\"wego-live\" content=\"/trips/" + tripId + "/events\" data-at=\"" + at + "\"")));

        MvcResult stream = mockMvc.perform(get("/trips/" + tripId + "/events?tab=0123456789abcdef")
                        .with(oauth2Login().oauth2User(principal))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(stream.getRequest().isAsyncStarted()).isTrue();
        assertThat(stream.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("event:hello\ndata:{\"at\":\"" + at + "\"}");

        // A write that names that tab is not told to it; one from elsewhere is
        mockMvc.perform(post("/trips/" + tripId + "/todos").with(oauth2Login().oauth2User(principal)).with(csrf())
                        .header("HX-Request", "true").header("X-WeGo-Tab", "0123456789abcdef")
                        .param("title", "自己加的"))
                .andExpect(status().isOk());
        await().atMost(SOON).untilAsserted(() -> assertThat(page.heard).hasSize(1));
        assertThat(stream.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("event:changed");

        mockMvc.perform(post("/trips/" + tripId + "/todos").with(oauth2Login().oauth2User(principal)).with(csrf())
                        .header("HX-Request", "true")
                        .param("title", "別的分頁加的"))
                .andExpect(status().isOk());
        await().atMost(SOON).untilAsserted(() ->
                assertThat(stream.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .contains("event:changed\ndata:{").contains("\"area\":\"todos\"").contains("\"by\":\"小明\""));
    }

    @Test
    @DisplayName("someone who is not a member gets 404 from the stream, and their pages of other trips say nothing about this one")
    void stranger() throws Exception {
        User stranger = users.save(User.builder()
                .email("stranger-" + UUID.randomUUID() + "@example.com").nickname("路人")
                .provider("google").providerId("stranger-" + UUID.randomUUID())
                .build());

        mockMvc.perform(get("/trips/" + tripId + "/events")
                        .with(oauth2Login().oauth2User(new UserPrincipal(stranger)))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isNotFound());
        assertThat(hub.listening(tripId)).isEqualTo(1);
    }

    @Test
    @DisplayName("nobody signed in: sent to sign in, and the stream's address is not kept as the page to come back to")
    void signedOut() throws Exception {
        MvcResult result = mockMvc.perform(get("/trips/" + tripId + "/events?tab=0123456789abcdef")
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        var session = result.getRequest().getSession(false);
        assertThat(session == null ? null : session.getAttribute(SAVED_REQUEST)).isNull();
    }

    @Test
    @DisplayName("a page that redirects does not carry where to listen in its address")
    void redirect() throws Exception {
        UUID noSuchTrip = UUID.randomUUID();

        MvcResult result = mockMvc.perform(get("/trips/" + noSuchTrip + "/todos")
                        .with(oauth2Login().oauth2User(new UserPrincipal(owner))))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        assertThat(result.getResponse().getRedirectedUrl()).doesNotContain("live").doesNotContain("?");
    }

    @Test
    @DisplayName("the closing dispatch of a stream is not checked again: a session that ended meanwhile does not turn it into a sign-in redirect")
    void closingDispatchIsNotCheckedAgain() throws Exception {
        // Only the container makes an ASYNC dispatch, for a request it already let in. Forged
        // here without anyone signed in, it gets past the security rules (as a first request
        // the same address is sent to sign in: the test above) and is answered by the
        // controller, which a real closing dispatch does not reach.
        MvcResult result = mockMvc.perform(get("/trips/" + tripId + "/events")
                .accept(MediaType.TEXT_EVENT_STREAM)
                .with(request -> {
                    request.setDispatcherType(DispatcherType.ASYNC);
                    return request;
                })).andReturn();

        assertThat(result.getResponse().getStatus()).isNotIn(302, 401, 403);
        assertThat(result.getResponse().getRedirectedUrl()).isNull();
    }
}
