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
import com.wego.service.StatisticsService;
import com.wego.service.TodoService;
import com.wego.service.TripOverviewViewHelper;
import com.wego.service.TripService;
import com.wego.service.TripViewHelper;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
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
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
@Import({TripViewHelper.class, TripOverviewViewHelper.class, TripOverviewModel.class, ViewerTime.class})
@ActiveProfiles("test")
class TripControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;

    @MockBean
    private TripService tripService;

    @MockBean
    private ActivityService activityService;

    @MockBean
    private TodoService todoService;

    @MockBean
    private ExpenseService expenseService;

    @MockBean
    private DocumentService documentService;

    @MockBean
    private SettlementService settlementService;

    @MockBean
    private StatisticsService statisticsService;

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

    @Nested
    @DisplayName("GET /trips")
    class ListTripsTests {

        @Test
        @DisplayName("should return trip list view with trips")
        void listTrips_authenticated_shouldReturnListView() throws Exception {
            Page<TripResponse> tripPage = new PageImpl<>(List.of(testTrip));
            when(tripService.getUserTrips(eq(userId), any(Pageable.class))).thenReturn(tripPage);

            mockMvc.perform(get("/trips").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/list"))
                    .andExpect(usesPageLayout(NAV_GLOBAL, "trips"))
                    .andExpect(model().attributeExists("trips", "name", "picture"))
                    .andExpect(model().attribute("name", "Test User"))
                    // The dashboard's greeting moved here when the two pages were merged
                    .andExpect(content().string(containsString("data-testid=\"trip-list-greeting\"")));
        }

        @Test
        @DisplayName("should return empty list when user has no trips")
        void listTrips_noTrips_shouldReturnEmptyList() throws Exception {
            Page<TripResponse> emptyPage = new PageImpl<>(Collections.emptyList());
            when(tripService.getUserTrips(eq(userId), any(Pageable.class))).thenReturn(emptyPage);

            mockMvc.perform(get("/trips").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/list"))
                    .andExpect(model().attribute("trips", Collections.emptyList()));
        }

        @Test
        @DisplayName("should redirect to login when not authenticated")
        void listTrips_notAuthenticated_shouldRedirect() throws Exception {
            mockMvc.perform(get("/trips"))
                    .andExpect(status().is3xxRedirection());
        }
    }

    @Nested
    @DisplayName("GET /trips/{id}")
    class ShowTripDetailTests {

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
        @DisplayName("should return create form view")
        void showCreateForm_shouldReturnView() throws Exception {
            mockMvc.perform(get("/trips/create").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/create"))
                    .andExpect(usesPageLayout(NAV_GLOBAL, "trips"))
                    .andExpect(model().attributeExists("name", "picture", "minDate", "isEdit", "trip"))
                    .andExpect(model().attribute("isEdit", false));
        }
    }

    @Nested
    @DisplayName("POST /trips/create")
    class CreateTripTests {

        @Test
        @DisplayName("should create trip and redirect")
        void createTrip_validData_shouldRedirect() throws Exception {
            TripResponse createdTrip = TripResponse.builder()
                    .id(tripId)
                    .title("New Trip")
                    .build();

            when(tripService.createTrip(any(), eq(testUser))).thenReturn(createdTrip);

            mockMvc.perform(post("/trips/create")
                            .param("title", "New Trip")
                            .param("description", "A description")
                            .param("startDate", LocalDate.now().plusDays(5).toString())
                            .param("endDate", LocalDate.now().plusDays(10).toString())
                            .with(oidcLogin())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId));
        }

        @Test
        @DisplayName("should return form with error when end date before start date")
        void createTrip_invalidDates_shouldReturnForm() throws Exception {
            mockMvc.perform(post("/trips/create")
                            .param("title", "New Trip")
                            .param("startDate", LocalDate.now().plusDays(10).toString())
                            .param("endDate", LocalDate.now().plusDays(5).toString())
                            .with(oidcLogin())
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/create"))
                    .andExpect(model().attributeExists("dateError"));
        }
    }

    @Nested
    @DisplayName("GET /trips/{id}/edit")
    class ShowEditFormTests {

        @Test
        @DisplayName("should return edit form for owner")
        void showEditForm_owner_shouldReturnForm() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            mockMvc.perform(get("/trips/{id}/edit", tripId).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/create"))
                    // Editing happens inside the trip: its navigation, on 總覽
                    .andExpect(usesPageLayout(NAV_TRIP, "overview"))
                    .andExpect(model().attribute("isEdit", true))
                    .andExpect(model().attributeExists("trip"));
        }

        @Test
        @DisplayName("should redirect when viewer tries to edit")
        void showEditForm_viewer_shouldRedirect() throws Exception {
            TripResponse.MemberSummary viewerMember = TripResponse.MemberSummary.builder()
                    .userId(userId)
                    .nickname("Test User")
                    .role(Role.VIEWER)
                    .build();

            TripResponse viewerTrip = TripResponse.builder()
                    .id(tripId)
                    .title("Tokyo Trip")
                    .startDate(LocalDate.now().plusDays(10))
                    .endDate(LocalDate.now().plusDays(15))
                    .members(List.of(viewerMember))
                    .build();

            when(tripService.getTrip(tripId, userId)).thenReturn(viewerTrip);

            mockMvc.perform(get("/trips/{id}/edit", tripId).with(oidcLogin()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId + "?error=access_denied"));
        }

        @Test
        @DisplayName("should redirect when trip not found")
        void showEditForm_notFound_shouldRedirect() throws Exception {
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

        @Test
        @DisplayName("should update trip and redirect")
        void updateTrip_validData_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(tripService.updateTrip(eq(tripId), any(), eq(userId))).thenReturn(testTrip);

            mockMvc.perform(post("/trips/{id}/edit", tripId)
                            .param("title", "Updated Trip")
                            .param("startDate", LocalDate.now().plusDays(10).toString())
                            .param("endDate", LocalDate.now().plusDays(15).toString())
                            .with(oidcLogin())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId));
        }

        @Test
        @DisplayName("should return form with error when dates invalid")
        void updateTrip_invalidDates_shouldReturnForm() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            mockMvc.perform(post("/trips/{id}/edit", tripId)
                            .param("title", "Updated Trip")
                            .param("startDate", LocalDate.now().plusDays(15).toString())
                            .param("endDate", LocalDate.now().plusDays(10).toString())
                            .with(oidcLogin())
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("trip/create"))
                    .andExpect(model().attributeExists("dateError"));
        }

        @Test
        @DisplayName("should redirect when viewer tries to update")
        void updateTrip_viewer_shouldRedirect() throws Exception {
            TripResponse.MemberSummary viewerMember = TripResponse.MemberSummary.builder()
                    .userId(userId)
                    .nickname("Test User")
                    .role(Role.VIEWER)
                    .build();

            TripResponse viewerTrip = TripResponse.builder()
                    .id(tripId)
                    .title("Tokyo Trip")
                    .startDate(LocalDate.now().plusDays(10))
                    .endDate(LocalDate.now().plusDays(15))
                    .members(List.of(viewerMember))
                    .build();

            when(tripService.getTrip(tripId, userId)).thenReturn(viewerTrip);

            mockMvc.perform(post("/trips/{id}/edit", tripId)
                            .param("title", "Updated")
                            .param("startDate", LocalDate.now().plusDays(10).toString())
                            .param("endDate", LocalDate.now().plusDays(15).toString())
                            .with(oidcLogin())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId + "?error=access_denied"));
        }
    }
}
