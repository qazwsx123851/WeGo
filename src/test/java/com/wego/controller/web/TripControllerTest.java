package com.wego.controller.web;

import com.wego.domain.trip.TripPhase;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.CategoryBreakdownResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TodoResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.TodoStatus;
import com.wego.entity.User;
import com.wego.security.UserPrincipal;
import com.wego.service.ActivityService;
import com.wego.service.DocumentService;
import com.wego.service.ExpenseService;
import com.wego.service.SettlementService;
import com.wego.service.ShareLinkService;
import com.wego.service.StatisticsService;
import com.wego.service.TodoService;
import com.wego.service.TripOverviewViewHelper;
import com.wego.service.TripService;
import com.wego.service.TripViewHelper;
import com.wego.service.UserService;
import com.wego.dto.request.CreateTripRequest;
import com.wego.dto.request.UpdateTripRequest;
import com.wego.exception.ValidationException;
import com.wego.service.TripListViewHelper;
import com.wego.service.external.StorageException;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import jakarta.servlet.http.Cookie;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.SAMPLE_ERROR;
import static com.wego.controller.web.LayoutAssertions.SAMPLE_SUCCESS;
import static com.wego.controller.web.LayoutAssertions.showsServerMessages;
import static com.wego.controller.web.LayoutAssertions.NAV_GLOBAL;
import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.showsAssistant;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for TripController (Web).
 *
 * @contract
 *   - Tests list, detail, create form, edit form endpoints
 *   - Verifies model attributes and view names
 *   - Tests authentication and permission checks
 */
@WebMvcTest(TripController.class)
@Import({TripViewHelper.class, TripListViewHelper.class, TripOverviewViewHelper.class, TripOverviewModel.class, ViewerTime.class})
@ActiveProfiles("test")
class TripControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private TripService tripService;

    @MockitoBean
    private ActivityService activityService;

    @MockitoBean
    private TodoService todoService;

    @MockitoBean
    private ExpenseService expenseService;

    @MockitoBean
    private DocumentService documentService;

    @MockitoBean
    private SettlementService settlementService;

    @MockitoBean
    private StatisticsService statisticsService;

    @MockitoBean
    private ShareLinkService shareLinkService;

    private UUID userId;
    private UUID tripId;
    private User testUser;
    private UserPrincipal testPrincipal;
    private TripResponse testTrip;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        tripId = UUID.randomUUID();

        testUser = User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("Test User")
                .avatarUrl("https://example.com/avatar.jpg")
                .provider("google")
                .providerId("google-id")
                .build();
        testPrincipal = new UserPrincipal(testUser);

        TripResponse.MemberSummary ownerMember = TripResponse.MemberSummary.builder()
                .userId(userId)
                .nickname("Test User")
                .role(Role.OWNER)
                .build();

        testTrip = TripResponse.builder()
                .id(tripId)
                .title("Tokyo Trip")
                .description("Summer vacation")
                .startDate(LocalDate.now().plusDays(10))
                .endDate(LocalDate.now().plusDays(15))
                .baseCurrency("TWD")
                .members(List.of(ownerMember))
                .build();

    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B htmx(B request) {
        return request.header("HX-Request", "true").with(oidcLogin()).with(csrf());
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B plain(B request) {
        return request.with(oidcLogin()).with(csrf());
    }

    private TripResponse tripAs(Role role) {
        return TripResponse.builder()
                .id(tripId)
                .title("Tokyo Trip")
                .description("Summer vacation")
                .startDate(LocalDate.now().plusDays(10))
                .endDate(LocalDate.now().plusDays(15))
                .baseCurrency("TWD")
                .members(List.of(
                        TripResponse.MemberSummary.builder().userId(UUID.randomUUID()).nickname("小明").role(Role.OWNER).build(),
                        TripResponse.MemberSummary.builder().userId(userId).nickname("Test User").role(role).build()))
                .build();
    }

    private static MockMultipartFile picture() {
        return new MockMultipartFile("coverImage", "cover.png", "image/png", new byte[] {1, 2, 3});
    }

    @Nested
    @DisplayName("GET /trips")
    class ListTripsTests {

        /** The day it is where the controller looks when the browser has not said where it is. */
        private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Taipei"));

        private TripResponse trip(String title, LocalDate start, LocalDate end) {
            return TripResponse.builder().id(UUID.randomUUID()).title(title).startDate(start).endDate(end)
                    .members(List.of(TripResponse.MemberSummary.builder()
                            .userId(userId).nickname("Test User").role(Role.OWNER).build()))
                    .build();
        }

        @Test
        @DisplayName("the trips as boarding passes, under way first, then coming up, then over")
        void listTrips_groups() throws Exception {
            when(tripService.getUserTrips(eq(userId), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
                    trip("去年的首爾", today.minusDays(40), today.minusDays(36)),
                    trip("下個月的大阪", today.plusDays(12), today.plusDays(15)),
                    trip("這幾天的東京", today.minusDays(1), today.plusDays(2)))));

            String html = body(mockMvc.perform(get("/trips").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.LIST_VIEW))
                    .andExpect(usesPageLayout(NAV_GLOBAL, "trips")));

            assertThat(html).contains("data-page=\"trips\"");
            assertThat(html).containsSubsequence("data-testid=\"trip-group-ongoing\"", "這幾天的東京",
                    "data-testid=\"trip-group-upcoming\"", "下個月的大阪",
                    "data-testid=\"trip-group-ended\"", "去年的首爾");
            assertThat(html).contains("第 2 天").contains("還有 12 天").contains("已結束");
            assertThat(html.split("data-testid=\"trip-card\"", -1)).hasSize(4);
            assertThat(html).containsPattern("data-testid=\"trip-list-greeting\"[^>]*>.{0,60}Test User");
            // A new trip is made in the page's sheet
            assertThat(html).containsPattern("<a [^>]*href=\"/trips/create\"[^>]*data-sheet-link[^>]*data-testid=\"trip-create\"");
            assertThat(html).doesNotContain("data-testid=\"empty-state\"");
        }

        @Test
        @DisplayName("no trips: the empty state leads to the form")
        void listTrips_empty() throws Exception {
            when(tripService.getUserTrips(eq(userId), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

            String html = body(mockMvc.perform(get("/trips").with(oidcLogin())).andExpect(status().isOk()));

            assertThat(html).contains("data-testid=\"empty-state\"").contains("還沒有行程");
            assertThat(html).containsPattern("<a [^>]*href=\"/trips/create\"[^>]*data-testid=\"trip-create-first\"");
            assertThat(html).doesNotContain("data-testid=\"trip-group-");
        }

        @Test
        @DisplayName("what the product is for is said until the reader has closed it")
        void listTrips_intro() throws Exception {
            when(tripService.getUserTrips(eq(userId), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

            String first = body(mockMvc.perform(get("/trips").with(oidcLogin())).andExpect(status().isOk()));
            assertThat(first).contains("data-testid=\"trip-intro\"")
                    .containsPattern("<form method=\"post\" action=\"/trips/intro\"[^>]*hx-post=\"/trips/intro\"")
                    .contains("hx-target=\"#trip-intro\"");

            String later = body(mockMvc.perform(get("/trips").with(oidcLogin())
                            .cookie(new Cookie(TripController.INTRO_COOKIE, "seen")))
                    .andExpect(status().isOk()));
            assertThat(later).doesNotContain("data-testid=\"trip-intro\"");
        }

        @Test
        @DisplayName("the day is the reader's: the same trip is under way for one reader and coming up for another")
        void listTrips_usesTheReadersDay() throws Exception {
            // These two zones are 26 hours apart: it is never the same day in both
            LocalDate startsThere = LocalDate.now(ZoneId.of("Pacific/Kiritimati"));
            when(tripService.getUserTrips(eq(userId), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(trip("東京", startsThere, startsThere.plusDays(3)))));

            String ahead = body(mockMvc.perform(get("/trips").with(oidcLogin())
                    .cookie(new Cookie(ViewerTime.COOKIE, "Pacific/Kiritimati"))));
            assertThat(ahead).contains("data-testid=\"trip-group-ongoing\"").contains("第 1 天");

            String behind = body(mockMvc.perform(get("/trips").with(oidcLogin())
                    .cookie(new Cookie(ViewerTime.COOKIE, "Etc/GMT+12"))));
            assertThat(behind).contains("data-testid=\"trip-group-upcoming\"").doesNotContain("trip-group-ongoing");
        }

        @Test
        @DisplayName("shows the server's success and error messages (listTrips)")
        void listTrips_showsServerMessages() throws Exception {
            when(tripService.getUserTrips(eq(userId), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

            mockMvc.perform(get("/trips").with(oidcLogin())
                            .flashAttr("success", SAMPLE_SUCCESS)
                            .flashAttr("error", SAMPLE_ERROR))
                    .andExpect(status().isOk())
                    .andExpect(showsServerMessages());
        }

        @Test
        @DisplayName("should redirect to login when not authenticated")
        void listTrips_notAuthenticated_shouldRedirect() throws Exception {
            mockMvc.perform(get("/trips"))
                    .andExpect(status().is3xxRedirection());
        }
    }

    @Nested
    @DisplayName("POST /trips/intro")
    class IntroTests {

        @Test
        @DisplayName("htmx: remembered in a cookie for a year, and nothing comes back in the card's place")
        void closeIntro_htmx() throws Exception {
            MvcResult result = mockMvc.perform(htmx(post("/trips/intro")))
                    .andExpect(status().isOk())
                    .andReturn();

            assertThat(result.getResponse().getHeader("Set-Cookie"))
                    .contains(TripController.INTRO_COOKIE + "=seen", "Path=/", "Max-Age=31536000", "HttpOnly", "SameSite=Lax");
            assertThat(result.getResponse().getContentAsString()).isBlank();
        }

        @Test
        @DisplayName("without JavaScript: the same cookie and back to the trip list")
        void closeIntro_plain() throws Exception {
            mockMvc.perform(plain(post("/trips/intro")))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(header().string("Set-Cookie", containsString(TripController.INTRO_COOKIE + "=seen")));
        }
    }

    @Nested
    @DisplayName("GET /trips/{id}")
    class ShowTripDetailTests {

        @Test
        @DisplayName("an open page asking again (X-WeGo-Refresh) gets what the overview shows, its people and its title, not a page")
        void showTripDetail_refresh() throws Exception {
            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin()).header("X-WeGo-Refresh", "1"))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.REFRESH_FRAGMENT))
                    .andExpect(content().string(containsString("<title>")))
                    .andExpect(content().string(containsString("id=\"main-content\"")))
                    .andExpect(content().string(containsString("data-live-area=\"trip members route expenses todos documents\"")))
                    .andExpect(content().string(containsString("data-live-href=\"/trips/" + tripId + "\"")))
                    // the people in the header go to their own place
                    .andExpect(content().string(containsString("id=\"trip-members\"")))
                    .andExpect(content().string(not(containsString("<html"))));
        }

        /** The day it is where the controller looks when the browser has not said where it is. */
        private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Taipei"));

        private TripResponse tripFrom(LocalDate start, LocalDate end, Role role) {
            return TripResponse.builder()
                    .id(tripId)
                    .title("Tokyo Trip")
                    .description("Summer vacation")
                    .startDate(start)
                    .endDate(end)
                    .baseCurrency("JPY")
                    .members(List.of(TripResponse.MemberSummary.builder()
                            .userId(userId).nickname("Test User").role(role).build()))
                    .build();
        }

        private ResultMatcher phaseIs(TripPhase phase) {
            return result -> {
                Object overview = result.getModelAndView().getModel().get("overview");
                assertThat(overview).isInstanceOf(TripOverviewViewHelper.Overview.class);
                assertThat(((TripOverviewViewHelper.Overview) overview).phase()).isEqualTo(phase);
            };
        }

        @BeforeEach
        void setUpDetail() {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        }

        @Test
        @DisplayName("before the trip: the days to go, the todos and the days; nothing of the other phases is loaded")
        void showTripDetail_beforeTheTrip() throws Exception {
            when(todoService.getTodosByTrip(tripId, userId)).thenReturn(List.of(
                    TodoResponse.builder().id(UUID.randomUUID()).title("換日圓").status(TodoStatus.PENDING).build()));

            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/view"))
                    .andExpect(usesPageLayout(NAV_TRIP, "overview"))
                    .andExpect(showsAssistant("/api/trips/" + tripId + "/chat", false))
                    .andExpect(model().attributeExists("trip", "members", "overview"))
                    .andExpect(model().attribute("tripBase", "/trips/" + tripId))
                    .andExpect(model().attribute("canEdit", true))
                    .andExpect(model().attribute("isOwner", true))
                    .andExpect(phaseIs(TripPhase.BEFORE))
                    .andExpect(content().string(containsString("data-phase=\"before\"")))
                    .andExpect(content().string(containsString("data-testid=\"trip-stat-lead\"")))
                    .andExpect(content().string(containsString("換日圓")))
                    .andExpect(content().string(containsString("data-testid=\"overview-day\"")))
                    .andExpect(content().string(containsString("href=\"/trips/" + tripId + "/edit\"")));

            verify(activityService).getActivitiesByTrip(tripId, userId);
            verify(expenseService, never()).getExpensesByTrip(any(), any());
            verify(settlementService, never()).calculateSettlement(any(), any());
            verify(statisticsService, never()).getCategoryBreakdown(any(), any());
        }

        @Test
        @DisplayName("during the trip: the stop one is at, the way to record an expense, what was spent today")
        void showTripDetail_duringTheTrip() throws Exception {
            when(tripService.getTrip(tripId, userId))
                    .thenReturn(tripFrom(today.minusDays(1), today.plusDays(1), Role.OWNER));
            // A stop that lasts the whole day: "now" at whatever time the test runs
            when(activityService.getActivitiesByTrip(tripId, userId)).thenReturn(List.of(ActivityResponse.builder()
                    .id(UUID.randomUUID()).day(2).sortOrder(0).startTime(LocalTime.MIDNIGHT)
                    .place(PlaceResponse.builder().name("上野公園").build()).build()));
            when(expenseService.getExpensesByTrip(tripId, userId)).thenReturn(List.of(ExpenseResponse.builder()
                    .id(UUID.randomUUID()).amount(new BigDecimal("4500")).currency("JPY").expenseDate(today).build()));

            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/view"))
                    .andExpect(phaseIs(TripPhase.DURING))
                    .andExpect(content().string(containsString("data-phase=\"during\"")))
                    .andExpect(content().string(containsString("data-testid=\"overview-stop-now\"")))
                    .andExpect(content().string(containsString("上野公園")))
                    .andExpect(content().string(containsString("href=\"/trips/" + tripId + "/expenses/create\"")))
                    .andExpect(content().string(containsString("¥4,500")));

            verify(documentService).getDocumentsByTrip(tripId, userId, false);
            verify(todoService, never()).getTodosByTrip(any(), any());
            verify(settlementService, never()).calculateSettlement(any(), any());
        }

        @Test
        @DisplayName("the first day and the last day of the trip are during it")
        void showTripDetail_firstAndLastDay() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(tripFrom(today, today.plusDays(3), Role.OWNER));
            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin())).andExpect(phaseIs(TripPhase.DURING));

            when(tripService.getTrip(tripId, userId)).thenReturn(tripFrom(today.minusDays(3), today, Role.OWNER));
            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin())).andExpect(phaseIs(TripPhase.DURING));
        }

        @Test
        @DisplayName("after the trip: what is still owed, the total, where the money went")
        void showTripDetail_afterTheTrip() throws Exception {
            when(tripService.getTrip(tripId, userId))
                    .thenReturn(tripFrom(today.minusDays(9), today.minusDays(5), Role.OWNER));
            when(settlementService.calculateSettlement(tripId, userId)).thenReturn(SettlementResponse.builder()
                    .settlements(List.of(SettlementResponse.SettlementItemResponse.builder()
                            .fromUserId(UUID.randomUUID()).fromUserName("美香")
                            .toUserId(userId).toUserName("Test User").amount(new BigDecimal("26833")).build()))
                    .totalExpenses(new BigDecimal("173200")).baseCurrency("JPY").expenseCount(12).build());
            when(statisticsService.getCategoryBreakdown(tripId, userId)).thenReturn(CategoryBreakdownResponse.builder()
                    .categories(List.of(CategoryBreakdownResponse.CategoryItem.builder()
                            .category("FOOD").amount(new BigDecimal("39100")).build()))
                    .build());

            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/view"))
                    .andExpect(phaseIs(TripPhase.AFTER))
                    .andExpect(content().string(containsString("data-phase=\"after\"")))
                    .andExpect(content().string(containsString("美香 付給 Test User")))
                    .andExpect(content().string(containsString("¥26,833")))
                    .andExpect(content().string(containsString("href=\"/trips/" + tripId + "/settlement\"")))
                    .andExpect(content().string(containsString("¥173,200")))
                    .andExpect(content().string(containsString("data-testid=\"overview-share\"")));

            verify(activityService, never()).getActivitiesByTrip(any(), any());
            verify(todoService, never()).getTodosByTrip(any(), any());
        }

        @Test
        @DisplayName("the day is the reader's: the same trip has begun for one reader and not for another")
        void showTripDetail_usesTheReadersDay() throws Exception {
            // These two zones are 26 hours apart: it is never the same day in both
            ZoneId ahead = ZoneId.of("Pacific/Kiritimati");
            LocalDate startsThere = LocalDate.now(ahead);
            when(tripService.getTrip(tripId, userId))
                    .thenReturn(tripFrom(startsThere, startsThere.plusDays(3), Role.OWNER));

            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin())
                            .cookie(new Cookie(ViewerTime.COOKIE, "Pacific/Kiritimati")))
                    .andExpect(phaseIs(TripPhase.DURING));
            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin())
                            .cookie(new Cookie(ViewerTime.COOKIE, "Etc/GMT+12")))
                    .andExpect(phaseIs(TripPhase.BEFORE));
        }

        @Test
        @DisplayName("a part that cannot be loaded is left out; the page is still shown")
        void showTripDetail_partFails_stillShown() throws Exception {
            when(todoService.getTodosByTrip(tripId, userId)).thenThrow(new IllegalStateException("database is away"));
            when(activityService.getActivitiesByTrip(tripId, userId)).thenThrow(new IllegalStateException("database is away"));

            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/view"))
                    .andExpect(phaseIs(TripPhase.BEFORE))
                    .andExpect(content().string(containsString("Tokyo Trip")));
        }

        @Test
        @DisplayName("shows the server's success and error messages (showTripDetail)")
        void showTripDetail_shouldReturnViewWithAttributes_showsServerMessages() throws Exception {
            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin())
                            .flashAttr("success", SAMPLE_SUCCESS)
                            .flashAttr("error", SAMPLE_ERROR))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/view"))
                    .andExpect(usesPageLayout(NAV_TRIP, "overview"))
                    .andExpect(showsServerMessages());
        }

        @Test
        @DisplayName("should redirect when trip not found")
        void showTripDetail_tripNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }

        @Test
        @DisplayName("a viewer is not offered the trip's settings or a way to record an expense")
        void showTripDetail_viewer_shouldNotCanEdit() throws Exception {
            when(tripService.getTrip(tripId, userId))
                    .thenReturn(tripFrom(today.minusDays(1), today.plusDays(1), Role.VIEWER));

            mockMvc.perform(get("/trips/{id}", tripId).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(model().attribute("canEdit", false))
                    .andExpect(model().attribute("isOwner", false))
                    .andExpect(content().string(not(containsString("data-testid=\"trip-edit\""))))
                    .andExpect(content().string(not(containsString("data-testid=\"overview-add-expense\""))))
                    .andExpect(content().string(containsString("data-testid=\"overview-route\"")));
        }
    }

    @Nested
    @DisplayName("GET /trips/create")
    class ShowCreateFormTests {

        @Test
        @DisplayName("htmx: the form alone, for the sheet")
        void showCreateForm_fragment() throws Exception {
            String html = body(mockMvc.perform(htmx(get("/trips/create")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.FORM_FRAGMENT)));

            assertThat(html).doesNotContain("<html").doesNotContain("trip-list-page");
            // Only the form: nothing else of the fragments file comes with it
            assertThat(html).doesNotContain("trip-intro");
            assertThat(html).contains("data-sheet-title=\"新增行程\"");
            assertThat(html).containsPattern("<form [^>]*enctype=\"multipart/form-data\"[^>]*action=\"/trips/create\"");
            assertThat(html).contains("hx-post=\"/trips/create\"", "hx-encoding=\"multipart/form-data\"",
                    "hx-target=\"#route-sheet-body\"");
            assertThat(html).contains("name=\"title\"", "name=\"startDate\"", "name=\"endDate\"",
                    "name=\"description\"", "name=\"coverImage\"");
            assertThat(html).contains("建立行程").doesNotContain("trip-delete").doesNotContain("trip-cover-now");
            // 取消 is a link back to the list
            assertThat(html).containsPattern("<a [^>]*href=\"/trips\"[^>]*data-sheet-close");
        }

        @Test
        @DisplayName("opened directly: the trip list with the form in the open sheet")
        void showCreateForm_page() throws Exception {
            when(tripService.getUserTrips(eq(userId), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(testTrip)));

            String html = body(mockMvc.perform(get("/trips/create").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.LIST_VIEW))
                    .andExpect(usesPageLayout(NAV_GLOBAL, "trips")));

            assertThat(html).contains("data-testid=\"trip-list-page\"").contains("Tokyo Trip");
            assertThat(html).contains("id=\"route-sheet\"").contains("data-testid=\"trip-form\"");
            assertThat(html).contains("data-testid=\"route-sheet-close\" href=\"/trips\"");
        }
    }

    @Nested
    @DisplayName("POST /trips/create")
    class CreateTripTests {

        private final String start = LocalDate.now().plusDays(10).toString();
        private final String end = LocalDate.now().plusDays(15).toString();

        @BeforeEach
        void created() {
            when(tripService.createTrip(any(CreateTripRequest.class), any(User.class))).thenReturn(testTrip);
        }

        private MockMultipartHttpServletRequestBuilder form(String title, String from, String to) {
            return multipart("/trips/create").param("title", title).param("description", "  夏天去  ")
                    .param("startDate", from).param("endDate", to);
        }

        @Test
        @DisplayName("makes the trip and leads to it with a message")
        void createTrip_ok() throws Exception {
            mockMvc.perform(plain(form("  Tokyo Trip  ", start, end)))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId))
                    .andExpect(flash().attribute("success", TripController.CREATED));

            ArgumentCaptor<CreateTripRequest> request = ArgumentCaptor.forClass(CreateTripRequest.class);
            verify(tripService).createTrip(request.capture(), any(User.class));
            assertThat(request.getValue().getTitle()).isEqualTo("Tokyo Trip");
            assertThat(request.getValue().getDescription()).isEqualTo("夏天去");
            assertThat(request.getValue().getStartDate()).hasToString(start);
            assertThat(request.getValue().getEndDate()).hasToString(end);
            assertThat(request.getValue().getBaseCurrency()).isEqualTo("TWD");
            verify(tripService, never()).uploadCoverImage(any(), any(), any());
        }

        @Test
        @DisplayName("htmx: the browser is sent to the new trip, the message goes with it")
        void createTrip_htmx() throws Exception {
            mockMvc.perform(htmx(form("Tokyo Trip", start, end)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("HX-Redirect", "/trips/" + tripId));
        }

        @Test
        @DisplayName("no name: the form again with the reason at the field and what was typed kept; nothing is made")
        void createTrip_noTitle() throws Exception {
            String html = body(mockMvc.perform(htmx(form("   ", start, end)))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.FORM_FRAGMENT)));

            assertThat(html).contains(TripController.TITLE_NEEDED);
            assertThat(html).containsPattern("name=\"title\"[^>]*aria-invalid=\"true\"|aria-invalid=\"true\"[^>]*name=\"title\"");
            assertThat(html).contains("value=\"" + start + "\"", "value=\"" + end + "\"").contains("夏天去");
            verify(tripService, never()).createTrip(any(), any());
        }

        @Test
        @DisplayName("a name or a description that is too long is refused")
        void createTrip_tooLong() throws Exception {
            String html = body(mockMvc.perform(htmx(multipart("/trips/create")
                            .param("title", "長".repeat(TripController.TITLE_MAX + 1))
                            .param("description", "長".repeat(TripController.DESCRIPTION_MAX + 1))
                            .param("startDate", start).param("endDate", end)))
                    .andExpect(status().isOk()));

            assertThat(html).contains(TripController.TITLE_TOO_LONG).contains(TripController.DESCRIPTION_TOO_LONG);
            verify(tripService, never()).createTrip(any(), any());
        }

        @Test
        @DisplayName("no dates, half the dates, or text that is not a date: asked to choose both")
        void createTrip_noDates() throws Exception {
            for (String[] dates : new String[][] {{"", ""}, {start, ""}, {"", end}, {"next week", end}}) {
                String html = body(mockMvc.perform(htmx(form("Tokyo Trip", dates[0], dates[1])))
                        .andExpect(status().isOk())
                        .andExpect(view().name(TripController.FORM_FRAGMENT)));
                assertThat(html).as(dates[0] + "/" + dates[1]).contains(TripController.DATES_NEEDED);
            }
            verify(tripService, never()).createTrip(any(), any());
        }

        @Test
        @DisplayName("the last day before the first: said at the dates")
        void createTrip_backwards() throws Exception {
            String html = body(mockMvc.perform(htmx(form("Tokyo Trip", end, start))).andExpect(status().isOk()));

            assertThat(html).contains(TripController.DATES_BACKWARDS);
            assertThat(html).containsPattern("<wego-date-range [^>]*data-invalid");
            verify(tripService, never()).createTrip(any(), any());
        }

        @Test
        @DisplayName("without JavaScript something to correct is the trip list with the form open, not a redirect")
        void createTrip_invalid_page() throws Exception {
            when(tripService.getUserTrips(eq(userId), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

            String html = body(mockMvc.perform(plain(form("", start, end)))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.LIST_VIEW)));

            assertThat(html).contains("id=\"route-sheet\"").contains(TripController.TITLE_NEEDED)
                    .contains("data-testid=\"trip-list-page\"");
        }

        @Test
        @DisplayName("a cover that cannot be one is said at the field before anything is made")
        void createTrip_coverRefused() throws Exception {
            Map<String, String> reasons = Map.of(
                    "FILE_TOO_LARGE", TripController.COVER_TOO_LARGE,
                    "UNSUPPORTED_FORMAT", TripController.COVER_FORMAT,
                    "INVALID_FILE_CONTENT", TripController.COVER_NOT_IMAGE);
            for (Map.Entry<String, String> reason : reasons.entrySet()) {
                doThrow(new ValidationException(reason.getKey(), "service wording"))
                        .when(tripService).validateCoverImage(any());

                String html = body(mockMvc.perform(htmx(multipart("/trips/create").file(picture())
                                .param("title", "Tokyo Trip").param("startDate", start).param("endDate", end)))
                        .andExpect(status().isOk())
                        .andExpect(view().name(TripController.FORM_FRAGMENT)));

                assertThat(html).as(reason.getKey()).contains(reason.getValue()).doesNotContain("service wording");
            }
            verify(tripService, never()).createTrip(any(), any());
        }

        @Test
        @DisplayName("with a cover: stored after the trip exists, then made the trip's")
        void createTrip_withCover() throws Exception {
            when(tripService.uploadCoverImage(eq(tripId), eq(userId), any())).thenReturn("https://files.example/cover.png");

            mockMvc.perform(plain(multipart("/trips/create").file(picture())
                            .param("title", "Tokyo Trip").param("startDate", start).param("endDate", end)))
                    .andExpect(redirectedUrl("/trips/" + tripId))
                    .andExpect(flash().attribute("success", TripController.CREATED));

            ArgumentCaptor<UpdateTripRequest> update = ArgumentCaptor.forClass(UpdateTripRequest.class);
            verify(tripService).updateTrip(eq(tripId), update.capture(), eq(userId));
            assertThat(update.getValue().getCoverImageUrl()).isEqualTo("https://files.example/cover.png");
            assertThat(update.getValue().getTitle()).isNull();
        }

        @Test
        @DisplayName("a cover that could not be stored does not undo the trip; the message says what is missing")
        void createTrip_coverNotStored() throws Exception {
            when(tripService.uploadCoverImage(eq(tripId), eq(userId), any())).thenThrow(new StorageException("bucket down"));

            mockMvc.perform(plain(multipart("/trips/create").file(picture())
                            .param("title", "Tokyo Trip").param("startDate", start).param("endDate", end)))
                    .andExpect(redirectedUrl("/trips/" + tripId))
                    .andExpect(flash().attribute("error", TripController.CREATED_WITHOUT_COVER));

            verify(tripService).createTrip(any(), any());
            verify(tripService, never()).updateTrip(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("GET /trips/{id}/edit")
    class ShowEditFormTests {

        @Test
        @DisplayName("the owner, htmx: the settings alone, filled in, with the way to delete the trip")
        void showEditForm_fragment() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            String html = body(mockMvc.perform(htmx(get("/trips/{id}/edit", tripId)))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.FORM_FRAGMENT)));

            assertThat(html).doesNotContain("<html").doesNotContain("trip-overview-page");
            assertThat(html).contains("data-sheet-title=\"行程設定\"");
            assertThat(html).contains("action=\"/trips/" + tripId + "/edit\"").contains("value=\"Tokyo Trip\"")
                    .contains("Summer vacation")
                    .contains("value=\"" + testTrip.getStartDate() + "\"", "value=\"" + testTrip.getEndDate() + "\"");
            assertThat(html).containsPattern("<a [^>]*href=\"/trips/" + tripId + "\"[^>]*data-sheet-close");
            // Deleting asks first, by name, and says it cannot be undone
            assertThat(html).containsPattern("<form [^>]*data-testid=\"trip-delete-form\"[^>]*action=\"/trips/" + tripId + "/delete\"");
            assertThat(html).contains("hx-confirm=\"刪除「Tokyo Trip」？\"").contains("無法復原").contains("data-confirm-danger");
            assertThat(html).doesNotContain("trip-cover-now").contains("加一張封面");
        }

        @Test
        @DisplayName("a trip with a cover shows it and offers to replace it")
        void showEditForm_cover() throws Exception {
            testTrip.setCoverImageUrl("https://files.example/cover.png");
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            String html = body(mockMvc.perform(htmx(get("/trips/{id}/edit", tripId))).andExpect(status().isOk()));

            assertThat(html).containsPattern("<img [^>]*src=\"https://files.example/cover.png\"[^>]*data-testid=\"trip-cover-now\"")
                    .contains("換一張封面");
        }

        @Test
        @DisplayName("the owner, opened directly: the overview with the settings in the open sheet")
        void showEditForm_page() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            String html = body(mockMvc.perform(get("/trips/{id}/edit", tripId).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.VIEW))
                    .andExpect(usesPageLayout(NAV_TRIP, "overview")));

            assertThat(html).contains("data-testid=\"trip-overview-page\"").contains("data-testid=\"trip-form\"");
            assertThat(html).contains("data-testid=\"route-sheet-close\" href=\"/trips/" + tripId + "\"");
        }

        @Test
        @DisplayName("an editor or a viewer: back to the overview, told that the settings are the owner's")
        void showEditForm_notOwner() throws Exception {
            for (Role role : List.of(Role.EDITOR, Role.VIEWER)) {
                when(tripService.getTrip(tripId, userId)).thenReturn(tripAs(role));

                mockMvc.perform(get("/trips/{id}/edit", tripId).with(oidcLogin()))
                        .andExpect(status().is3xxRedirection())
                        .andExpect(redirectedUrl("/trips/" + tripId))
                        .andExpect(flash().attribute("error", TripController.OWNER_ONLY));
                mockMvc.perform(htmx(get("/trips/{id}/edit", tripId)))
                        .andExpect(status().isOk())
                        .andExpect(header().string("HX-Redirect", "/trips/" + tripId));
            }
        }

        @Test
        @DisplayName("a trip that cannot be opened: the trip list says so")
        void showEditForm_notFound() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get("/trips/{id}/edit", tripId).with(oidcLogin()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }
    }

    @Nested
    @DisplayName("POST /trips/{id}/edit")
    class UpdateTripTests {

        private final String start = LocalDate.now().plusDays(20).toString();
        private final String end = LocalDate.now().plusDays(23).toString();

        private MockMultipartHttpServletRequestBuilder form(String title) {
            return multipart("/trips/{id}/edit", tripId).param("title", title).param("description", "")
                    .param("startDate", start).param("endDate", end);
        }

        @BeforeEach
        void owner() {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        }

        @Test
        @DisplayName("saves and leads back to the overview with a message")
        void updateTrip_ok() throws Exception {
            mockMvc.perform(plain(form(" Osaka Trip ")))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId))
                    .andExpect(flash().attribute("success", TripController.SAVED));

            ArgumentCaptor<UpdateTripRequest> request = ArgumentCaptor.forClass(UpdateTripRequest.class);
            verify(tripService).updateTrip(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getTitle()).isEqualTo("Osaka Trip");
            // An emptied description is saved as empty, not left as it was
            assertThat(request.getValue().getDescription()).isEmpty();
            assertThat(request.getValue().getStartDate()).hasToString(start);
            assertThat(request.getValue().getEndDate()).hasToString(end);
            assertThat(request.getValue().getCoverImageUrl()).isNull();
            verify(tripService, never()).uploadCoverImage(any(), any(), any());
            verify(tripService, never()).deleteCoverImage(any());
        }

        @Test
        @DisplayName("htmx: the overview's content and the page's title again, and the sheet closes")
        void updateTrip_htmx() throws Exception {
            MvcResult result = mockMvc.perform(htmx(form("Osaka Trip")))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.SAVED_FRAGMENT))
                    .andExpect(header().string("HX-Retarget", "#main-content"))
                    .andExpect(header().string("HX-Reswap", "outerHTML"))
                    .andExpect(header().string("HX-Trigger", containsString(BaseWebController.SHEET_DONE_EVENT)))
                    .andReturn();

            String html = result.getResponse().getContentAsString().replaceAll("\\s+", " ");
            assertThat(html).doesNotContain("<html").doesNotContain("hx-swap-oob");
            assertThat(html).contains("<title>Tokyo Trip - Plan Pin</title>");
            assertThat(html).containsPattern("<main id=\"main-content\"[^>]*data-testid=\"trip-overview-page\"");
            verify(tripService).updateTrip(eq(tripId), any(UpdateTripRequest.class), eq(userId));
        }

        @Test
        @DisplayName("something to correct: the settings again with the reason; nothing is changed")
        void updateTrip_invalid() throws Exception {
            String html = body(mockMvc.perform(htmx(multipart("/trips/{id}/edit", tripId)
                            .param("title", "").param("startDate", end).param("endDate", start)))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.FORM_FRAGMENT)));

            assertThat(html).contains(TripController.TITLE_NEEDED).contains(TripController.DATES_BACKWARDS);
            assertThat(html).contains("data-sheet-title=\"行程設定\"").contains("trip-delete");
            verify(tripService, never()).updateTrip(any(), any(), any());
        }

        @Test
        @DisplayName("a new cover replaces the old one, which is removed from storage")
        void updateTrip_newCover() throws Exception {
            testTrip.setCoverImageUrl("https://files.example/old.png");
            when(tripService.uploadCoverImage(eq(tripId), eq(userId), any())).thenReturn("https://files.example/new.png");

            mockMvc.perform(plain(multipart("/trips/{id}/edit", tripId).file(picture())
                            .param("title", "Tokyo Trip").param("startDate", start).param("endDate", end)))
                    .andExpect(redirectedUrl("/trips/" + tripId));

            ArgumentCaptor<UpdateTripRequest> request = ArgumentCaptor.forClass(UpdateTripRequest.class);
            verify(tripService).updateTrip(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getCoverImageUrl()).isEqualTo("https://files.example/new.png");
            verify(tripService).deleteCoverImage("https://files.example/old.png");
        }

        @Test
        @DisplayName("a new cover that could not be stored: said at the field; nothing is changed")
        void updateTrip_coverNotStored() throws Exception {
            when(tripService.uploadCoverImage(eq(tripId), eq(userId), any())).thenThrow(new StorageException("bucket down"));

            String html = body(mockMvc.perform(htmx(multipart("/trips/{id}/edit", tripId).file(picture())
                            .param("title", "Osaka Trip").param("startDate", start).param("endDate", end)))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.FORM_FRAGMENT)));

            assertThat(html).contains(TripController.COVER_NOT_SAVED).contains("value=\"Osaka Trip\"")
                    .doesNotContain("bucket down");
            verify(tripService, never()).updateTrip(any(), any(), any());
        }

        @Test
        @DisplayName("an editor or a viewer: back to the overview, told why; nothing is changed")
        void updateTrip_notOwner() throws Exception {
            for (Role role : List.of(Role.EDITOR, Role.VIEWER)) {
                when(tripService.getTrip(tripId, userId)).thenReturn(tripAs(role));

                mockMvc.perform(plain(form("Osaka Trip")))
                        .andExpect(status().is3xxRedirection())
                        .andExpect(redirectedUrl("/trips/" + tripId))
                        .andExpect(flash().attribute("error", TripController.OWNER_ONLY));
            }
            verify(tripService, never()).updateTrip(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("POST /trips/{id}/delete")
    class DeleteTripTests {

        @Test
        @DisplayName("the owner: the trip is deleted and the trip list says which one")
        void deleteTrip_owner() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            mockMvc.perform(plain(post("/trips/{id}/delete", tripId).param("confirmed", "true")))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("success", "已刪除行程：Tokyo Trip"));

            verify(tripService).deleteTrip(tripId, userId);
        }

        @Test
        @DisplayName("without JavaScript nothing has asked yet: the first request is answered with the question")
        void deleteTrip_asksFirst() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            String html = body(mockMvc.perform(plain(post("/trips/{id}/delete", tripId)))
                    .andExpect(status().isOk())
                    .andExpect(view().name(TripController.VIEW))
                    .andExpect(usesPageLayout(NAV_TRIP, "overview")));

            assertThat(html).contains("id=\"route-sheet\"").contains("data-testid=\"trip-delete-check\"")
                    .contains("刪除「Tokyo Trip」？").contains("無法復原");
            assertThat(html).containsPattern("<form method=\"post\" action=\"/trips/" + tripId + "/delete\"")
                    .contains("name=\"confirmed\" value=\"true\"");
            // The way back is the settings, and closing the sheet is the overview
            assertThat(html).containsPattern("<a [^>]*href=\"/trips/" + tripId + "/edit\"[^>]*data-testid=\"trip-delete-back\"");
            assertThat(html).contains("data-testid=\"route-sheet-close\" href=\"/trips/" + tripId + "\"");
            verify(tripService, never()).deleteTrip(any(), any());
        }

        @Test
        @DisplayName("htmx: the browser is sent to the trip list, the message goes with it")
        void deleteTrip_htmx() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            mockMvc.perform(htmx(post("/trips/{id}/delete", tripId)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("HX-Redirect", "/trips"));

            verify(tripService).deleteTrip(tripId, userId);
        }

        @Test
        @DisplayName("an editor or a viewer: back to the overview, told why; nothing is deleted")
        void deleteTrip_notOwner() throws Exception {
            for (Role role : List.of(Role.EDITOR, Role.VIEWER)) {
                when(tripService.getTrip(tripId, userId)).thenReturn(tripAs(role));

                mockMvc.perform(plain(post("/trips/{id}/delete", tripId)))
                        .andExpect(status().is3xxRedirection())
                        .andExpect(redirectedUrl("/trips/" + tripId))
                        .andExpect(flash().attribute("error", TripController.DELETE_OWNER_ONLY));
            }
            verify(tripService, never()).deleteTrip(any(), any());
        }

        @Test
        @DisplayName("a trip that cannot be opened: the trip list says so")
        void deleteTrip_notFound() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(plain(post("/trips/{id}/delete", tripId)))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
            verify(tripService, never()).deleteTrip(any(), any());
        }

        @Test
        @DisplayName("without the CSRF token nothing is deleted")
        void deleteTrip_noCsrf() throws Exception {
            mockMvc.perform(post("/trips/{id}/delete", tripId).with(oidcLogin()))
                    .andExpect(status().isForbidden());
            verify(tripService, never()).deleteTrip(any(), any());
        }
    }
}
