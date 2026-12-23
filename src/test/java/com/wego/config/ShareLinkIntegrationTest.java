package com.wego.config;

import com.wego.controller.web.OfflineReading;
import com.wego.dto.request.CreateTodoRequest;
import com.wego.dto.request.CreateTripRequest;
import com.wego.entity.User;
import com.wego.repository.ShareLinkRepository;
import com.wego.repository.TodoRepository;
import com.wego.repository.UserRepository;
import com.wego.security.ShareViewerFilter;
import com.wego.security.UserPrincipal;
import com.wego.service.ShareLinkService;
import com.wego.service.TodoService;
import com.wego.service.TripService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sharing a trip with a link, with everything real: the security rules, the filter that
 * makes a reader of whoever opened the link, the pages' controllers, the services'
 * permission checks and the layout (ADR-011).
 *
 * share.spec.ts opens every page of a shared trip in a browser.
 *
 * @contract
 *   - tests: ShareController, ShareViewerFilter behind the real SecurityConfig,
 *            PermissionChecker's answer for a share link's reader, the layout's note
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Sharing a trip with a link, wired together")
class ShareLinkIntegrationTest {

    private static final String NOTE = "data-testid=\"share-note\"";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private TripService tripService;
    @Autowired
    private TodoService todoService;
    @Autowired
    private TodoRepository todos;
    @Autowired
    private ShareLinkService shareLinkService;
    @Autowired
    private ShareLinkRepository shareLinks;

    private User owner;
    private UUID tripId;
    private String link;

    @BeforeEach
    void setUp() {
        owner = user("小明");
        tripId = tripService.createTrip(CreateTripRequest.builder()
                .title("東京四天").startDate(LocalDate.now().plusDays(10)).endDate(LocalDate.now().plusDays(13))
                .build(), owner).getId();
        todoService.createTodo(tripId, CreateTodoRequest.builder().title("訂機票").build(), owner.getId());
        String address = shareLinkService.start(tripId, owner.getId());
        link = address.substring(address.indexOf("/share/"));
    }

    private User user(String name) {
        return users.save(User.builder()
                .email("share-" + UUID.randomUUID() + "@example.com").nickname(name)
                .provider("google").providerId("share-" + UUID.randomUUID())
                .build());
    }

    private String todosPage() {
        return "/trips/" + tripId + "/todos";
    }

    /** A browser in which the trip's share link was opened, signed in as nobody. */
    private MockHttpSession reader() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get(link).session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/" + tripId));
        return session;
    }

    @Test
    @DisplayName("without the link a stranger is sent to sign in, as before")
    void stranger() throws Exception {
        mockMvc.perform(get(todosPage()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("whoever opened the link reads the trip's pages without signing in, and is told that reading is all")
    void reader_reads() throws Exception {
        MockHttpSession session = reader();

        mockMvc.perform(get(todosPage()).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("訂機票")))
                .andExpect(content().string(containsString(NOTE)))
                .andExpect(content().string(containsString("這是分享給你的行程，只能看，不能修改。")))
                .andExpect(content().string(containsString("data-share=\"true\"")))
                // Nothing to add or change is offered
                .andExpect(content().string(not(containsString("data-testid=\"todo-add\""))))
                // The trip is not kept on the device, the page does not listen, there is no assistant
                .andExpect(header().doesNotExist(OfflineReading.HEADER))
                .andExpect(content().string(not(containsString("name=\"wego-offline\""))))
                .andExpect(content().string(not(containsString("name=\"wego-live\""))))
                .andExpect(content().string(not(containsString("data-testid=\"chat-toggle\""))));

        mockMvc.perform(get("/trips/" + tripId + "/expenses").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(NOTE)))
                .andExpect(content().string(containsString("data-testid=\"expense-tab-team\"")))
                // A reader is nobody in the trip: no spending of their own
                .andExpect(content().string(not(containsString("data-testid=\"expense-tab-personal\""))));
    }

    @Test
    @DisplayName("the pages that read stops - the overview, the route, the documents - open for a reader too, with the note and nothing to change")
    void reader_readsThePagesWithStops() throws Exception {
        MockHttpSession session = reader();

        for (String path : new String[] {"/trips/" + tripId, "/trips/" + tripId + "/activities",
                "/trips/" + tripId + "/documents"}) {
            mockMvc.perform(get(path).session(session))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(NOTE)))
                    .andExpect(content().string(containsString("data-share=\"true\"")))
                    .andExpect(header().doesNotExist(OfflineReading.HEADER))
                    .andExpect(content().string(not(containsString("data-testid=\"route-add\""))))
                    .andExpect(content().string(not(containsString("data-testid=\"document-upload-open\""))))
                    .andExpect(content().string(not(containsString("data-testid=\"overview-add-expense\""))))
                    .andExpect(content().string(not(containsString("data-testid=\"trip-edit\""))));
        }
    }

    @Test
    @DisplayName("the members can be read; the links, the form for someone without an account and leaving are not offered")
    void reader_members() throws Exception {
        mockMvc.perform(get("/trips/" + tripId + "/members").header("HX-Request", "true").session(reader()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("小明")))
                .andExpect(content().string(not(containsString("（你）"))))
                .andExpect(content().string(not(containsString("member-invite"))))
                .andExpect(content().string(not(containsString("member-share"))))
                .andExpect(content().string(not(containsString("member-waiting"))))
                .andExpect(content().string(not(containsString("member-leave"))));
    }

    @Test
    @DisplayName("the link opens this trip only: the trip list, the profile and another trip still ask to sign in")
    void reader_elsewhere() throws Exception {
        MockHttpSession session = reader();
        UUID other = tripService.createTrip(CreateTripRequest.builder()
                .title("大阪三天").startDate(LocalDate.now().plusDays(20)).endDate(LocalDate.now().plusDays(22))
                .build(), owner).getId();

        for (String path : new String[] {"/trips", "/profile", "/trips/create", "/trips/" + other + "/todos"}) {
            mockMvc.perform(get(path).session(session))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));
        }
    }

    @Test
    @DisplayName("a reader changes nothing: every write is refused before it reaches a controller")
    void reader_writes() throws Exception {
        MockHttpSession session = reader();
        long before = todos.count();

        mockMvc.perform(post(todosPage()).session(session).with(csrf()).param("title", "多帶一把傘"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(todosPage()).session(session).with(csrf()).header("HX-Request", "true").param("title", "多帶一把傘"))
                .andExpect(status().isOk())
                .andExpect(header().string("HX-Trigger", ShareViewerFilter.PROMPT_EVENT))
                .andExpect(header().string("HX-Reswap", "none"));
        // What a viewing member may still write: their own spending, leaving the trip
        mockMvc.perform(post("/trips/" + tripId + "/personal-expenses").session(session).with(csrf())
                        .param("description", "咖啡").param("amount", "100"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/trips/" + tripId + "/members/leave").session(session).with(csrf()))
                .andExpect(status().isForbidden());
        // Nor may a reader stop the sharing, or share anything
        mockMvc.perform(post("/trips/" + tripId + "/members/share/stop").session(session).with(csrf()))
                .andExpect(status().isForbidden());

        assertThat(todos.count()).isEqualTo(before);
        assertThat(shareLinks.existsByTripId(tripId)).isTrue();
    }

    @Test
    @DisplayName("the page of a reader's own spending does not exist for them")
    void reader_personal() throws Exception {
        mockMvc.perform(get("/trips/" + tripId + "/expenses").param("tab", "personal").session(reader()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("sharing stopped: the reader's next page says the link no longer works, and the link opens nothing")
    void stopped() throws Exception {
        MockHttpSession session = reader();

        shareLinkService.stop(tripId, owner.getId());

        mockMvc.perform(get(todosPage()).session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/share"));
        mockMvc.perform(get("/share").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("這個分享連結已經停止")));
        // The session has forgotten the trip: now it is an address like any other
        mockMvc.perform(get(todosPage()).session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get(link))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("這個分享連結已經停止")))
                .andExpect(content().string(not(containsString("東京四天"))));
    }

    @Test
    @DisplayName("sharing again makes a new link; the old one stays dead")
    void sharedAgain() throws Exception {
        shareLinkService.stop(tripId, owner.getId());
        String address = shareLinkService.start(tripId, owner.getId());
        String next = address.substring(address.indexOf("/share/"));

        assertThat(next).isNotEqualTo(link);
        mockMvc.perform(get(link)).andExpect(status().isOk());
        mockMvc.perform(get(next)).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/trips/" + tripId));
    }

    @Test
    @DisplayName("an address that is not a share link says so and starts no session")
    void notALink() throws Exception {
        for (String path : new String[] {"/share/not-a-real-token", "/share/has.dots", "/share"}) {
            MockHttpSession session = (MockHttpSession) mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("data-testid=\"share-ended\"")))
                    .andReturn().getRequest().getSession(false);
            assertThat(session == null || session.getAttribute("wego.shared-trips") == null).as(path).isTrue();
        }
    }

    @Test
    @DisplayName("a member who opens the link goes to the trip as themselves, and can still change it")
    void member() throws Exception {
        MockHttpSession session = new MockHttpSession();
        UserPrincipal principal = new UserPrincipal(owner);

        mockMvc.perform(get(link).session(session).with(oauth2Login().oauth2User(principal)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/" + tripId));
        assertThat(session.getAttribute("wego.shared-trips")).isNull();

        mockMvc.perform(get(todosPage()).session(session).with(oauth2Login().oauth2User(principal)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(NOTE))));
    }

    @Test
    @DisplayName("someone signed in who is not a member reads the trip through the link and stays signed in as themselves")
    void signedInStranger() throws Exception {
        MockHttpSession session = new MockHttpSession();
        UserPrincipal principal = new UserPrincipal(user("阿哲"));

        mockMvc.perform(get(link).session(session).with(oauth2Login().oauth2User(principal)))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get(todosPage()).session(session).with(oauth2Login().oauth2User(principal)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(NOTE)));
        mockMvc.perform(post(todosPage()).session(session).with(oauth2Login().oauth2User(principal)).with(csrf())
                        .param("title", "多帶一把傘"))
                .andExpect(status().isForbidden());
        // Their own pages are their own
        mockMvc.perform(get("/trips").session(session).with(oauth2Login().oauth2User(principal)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(NOTE))));
    }

    @Test
    @DisplayName("a member's page says that the trip is shared; the links are for those who may hand them out")
    void membersSeeThatItIsShared() throws Exception {
        mockMvc.perform(get("/trips/" + tripId + "/members").header("HX-Request", "true")
                        .with(oauth2Login().oauth2User(new UserPrincipal(owner))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-testid=\"member-share-on\"")))
                .andExpect(content().string(containsString(link)))
                .andExpect(content().string(containsString("data-testid=\"member-share-stop\"")));
    }
}
