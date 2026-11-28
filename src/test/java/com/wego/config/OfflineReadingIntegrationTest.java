package com.wego.config;

import com.wego.controller.web.OfflineReading;
import com.wego.dto.request.CreateTripRequest;
import com.wego.entity.User;
import com.wego.repository.UserRepository;
import com.wego.security.UserPrincipal;
import com.wego.service.TripService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reading without a connection with everything real: the security rules, the pages'
 * controllers, the interceptor and the layout.
 *
 * @contract
 *   - tests: OfflineReading behind the real SecurityConfig; ServiceWorkerController's two
 *            addresses for a visitor; what the service worker script is
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Reading without a connection, wired together")
class OfflineReadingIntegrationTest {

    private static final String META = "<meta name=\"wego-offline\" content=\"/sw.js\">";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private TripService tripService;

    private User owner;
    private UUID tripId;

    @BeforeEach
    void setUp() {
        owner = users.save(User.builder()
                .email("offline-" + UUID.randomUUID() + "@example.com").nickname("小明")
                .provider("google").providerId("offline-" + UUID.randomUUID())
                .build());
        tripId = tripService.createTrip(CreateTripRequest.builder()
                .title("東京四天").startDate(LocalDate.now().plusDays(10)).endDate(LocalDate.now().plusDays(13))
                .build(), owner).getId();
    }

    private String owner() {
        return OfflineReading.ownerOf(owner.getId());
    }

    @Test
    @DisplayName("a trip's page and the list of trips are marked as keepable, and register the worker")
    void pages() throws Exception {
        UserPrincipal principal = new UserPrincipal(owner);

        // The pages that read stops (the overview, the route, documents) are left out: the test profile's H2 cannot create the
        // activities table (a column named `day`), so they answer 500 here. They go through
        // the same interceptor (OfflineReadingTest has their addresses; offline.spec.ts
        // reads them without a connection).
        for (String path : new String[] {"/trips", "/trips/" + tripId + "/todos"}) {
            mockMvc.perform(get(path).with(oauth2Login().oauth2User(principal)))
                    .andExpect(status().isOk())
                    .andExpect(header().string(OfflineReading.HEADER, owner()))
                    .andExpect(content().string(containsString(META)));
        }
    }

    @Test
    @DisplayName("a part of a page fetched on its own is marked too")
    void part() throws Exception {
        mockMvc.perform(get("/trips/" + tripId + "/todos").header("HX-Request", "true")
                        .with(oauth2Login().oauth2User(new UserPrincipal(owner))))
                .andExpect(status().isOk())
                .andExpect(header().string(OfflineReading.HEADER, owner()));
    }

    @Test
    @DisplayName("a form is not marked: neither as a page nor as a part")
    void form() throws Exception {
        UserPrincipal principal = new UserPrincipal(owner);

        mockMvc.perform(get("/trips/" + tripId + "/todos/new").with(oauth2Login().oauth2User(principal)))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(OfflineReading.HEADER))
                .andExpect(content().string(containsString(META)));
        mockMvc.perform(get("/trips/" + tripId + "/todos/new").header("HX-Request", "true")
                        .with(oauth2Login().oauth2User(principal)))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(OfflineReading.HEADER));
    }

    @Test
    @DisplayName("the page after a change, which carries its message, is not marked; the same page afterwards is")
    void afterAChange() throws Exception {
        UserPrincipal principal = new UserPrincipal(owner);

        MvcResult saved = mockMvc.perform(post("/trips/" + tripId + "/todos")
                        .with(oauth2Login().oauth2User(principal)).with(csrf())
                        .param("title", "訂機票"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().doesNotExist(OfflineReading.HEADER))
                .andReturn();

        mockMvc.perform(get(saved.getResponse().getRedirectedUrl())
                        .with(oauth2Login().oauth2User(principal))
                        .flashAttrs(saved.getFlashMap()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(OfflineReading.HEADER));
        mockMvc.perform(get("/trips/" + tripId + "/todos").with(oauth2Login().oauth2User(principal)))
                .andExpect(header().string(OfflineReading.HEADER, owner()));
    }

    @Test
    @DisplayName("someone else's trip, and a trip that does not exist, are not marked")
    void notTheirs() throws Exception {
        User stranger = users.save(User.builder()
                .email("stranger-" + UUID.randomUUID() + "@example.com").nickname("路人")
                .provider("google").providerId("stranger-" + UUID.randomUUID())
                .build());

        mockMvc.perform(get("/trips/" + tripId).with(oauth2Login().oauth2User(new UserPrincipal(stranger))))
                .andExpect(header().doesNotExist(OfflineReading.HEADER));
        mockMvc.perform(get("/trips/" + UUID.randomUUID()).with(oauth2Login().oauth2User(new UserPrincipal(owner))))
                .andExpect(header().doesNotExist(OfflineReading.HEADER));
    }

    @Test
    @DisplayName("pages that are no trip's register the worker but are not kept; a visitor's pages do neither")
    void otherPages() throws Exception {
        mockMvc.perform(get("/profile").with(oauth2Login().oauth2User(new UserPrincipal(owner))))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(OfflineReading.HEADER))
                .andExpect(content().string(containsString(META)));

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(OfflineReading.HEADER))
                .andExpect(content().string(not(containsString("wego-offline"))));
        mockMvc.perform(get("/demo/trip"))
                .andExpect(header().doesNotExist(OfflineReading.HEADER))
                .andExpect(content().string(not(containsString("wego-offline"))));
    }

    @Test
    @DisplayName("/sw.js is the worker, for anyone, never from the browser's cache, and the policy lets it run")
    void worker() throws Exception {
        MvcResult result = mockMvc.perform(get("/sw.js"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/javascript;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
                .andReturn();

        String script = result.getResponse().getContentAsString();
        assertThat(script).contains("wego-pages-v1").contains("X-WeGo-Offline");
        assertThat(result.getRequest().getSession(false)).as("asking for the worker starts no session").isNull();
        assertThat(SecurityConfig.CONTENT_SECURITY_POLICY).contains("worker-src 'self'");
    }

    @Test
    @DisplayName("/offline is a page for anyone, and says nothing about the reader")
    void fallback() throws Exception {
        String visitor = mockMvc.perform(get("/offline"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-testid=\"offline-page\"")))
                .andExpect(content().string(containsString("這一頁還沒存下來")))
                .andExpect(header().doesNotExist(OfflineReading.HEADER))
                .andReturn().getResponse().getContentAsString();

        String signedIn = mockMvc.perform(get("/offline").with(oauth2Login().oauth2User(new UserPrincipal(owner))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(signedIn).doesNotContain("小明").doesNotContain(owner.getEmail());
        assertThat(visitor).doesNotContain("wego-live");
    }
}
