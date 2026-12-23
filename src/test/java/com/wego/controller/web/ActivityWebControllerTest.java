package com.wego.controller.web;

import tools.jackson.databind.ObjectMapper;
import com.wego.dto.request.CreateActivityRequest;
import com.wego.dto.request.ReorderActivitiesRequest;
import com.wego.dto.request.UpdateActivityRequest;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.RecalculationResult;
import com.wego.dto.response.RouteOptimizationResponse;
import com.wego.dto.response.TripResponse;
import com.wego.dto.response.WeatherForecast;
import com.wego.dto.response.WeatherResponse;
import com.wego.entity.Role;
import com.wego.entity.TransportMode;
import com.wego.entity.TransportSource;
import com.wego.entity.TransportWarning;
import com.wego.entity.User;
import com.wego.exception.BusinessException;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.security.UserPrincipal;
import com.wego.service.ActivityService;
import com.wego.service.ExpenseService;
import com.wego.domain.permission.PermissionChecker;
import com.wego.service.PlaceService;
import com.wego.service.StopService;
import com.wego.service.RateLimitService;
import com.wego.service.RouteViewHelper;
import com.wego.service.TripService;
import com.wego.service.UserService;
import com.wego.service.WeatherService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.wego.controller.web.WebTestSupport.sentBack;
import static com.wego.controller.web.WebTestSupport.body;
import static com.wego.controller.web.WebTestSupport.sheetDoneMessage;
import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for ActivityWebController.
 *
 * @contract
 *   - The route page: one day at a time, what an editor and a viewer get, the day alone
 *     for the day tabs
 *   - The sheet's addresses (a stop, the form, a copy, the shorter order): a fragment for
 *     htmx, the whole page with the sheet open when opened directly
 *   - Adding, editing, deleting, reordering, applying a shorter order, recalculating: the
 *     answer to htmx and to a plain form post
 *   - 200 / 403 / 404 for every address
 */
@WebMvcTest(ActivityWebController.class)
// StopService is the real one: what the form becomes (the place, then the stop) is checked here end to end
@Import({RouteViewHelper.class, ViewerTime.class, StopService.class})
@ActiveProfiles("test")
class ActivityWebControllerTest {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private TripService tripService;

    @MockitoBean
    private ActivityService activityService;

    @MockitoBean
    private PlaceService placeService;

    @MockitoBean
    private PermissionChecker permissionChecker;

    @MockitoBean
    private ExpenseService expenseService;

    @MockitoBean
    private WeatherService weatherService;

    @MockitoBean
    private RateLimitService rateLimitService;

    private UUID userId;
    private UUID tripId;
    private UserPrincipal testPrincipal;
    private TripResponse testTrip;
    private LocalDate start;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        tripId = UUID.randomUUID();

        User testUser = User.builder()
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

        // Four days, well ahead: no day is today and no forecast reaches it
        start = LocalDate.now(TAIPEI).plusDays(20);
        testTrip = TripResponse.builder()
                .id(tripId)
                .title("Tokyo Trip")
                .startDate(start)
                .endDate(start.plusDays(3))
                .baseCurrency("JPY")
                .members(List.of(ownerMember))
                .build();

        when(rateLimitService.isAllowed(anyString(), anyInt())).thenReturn(true);
    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    private String base() {
        return "/trips/" + tripId;
    }

    private MockHttpServletRequestBuilder htmx(MockHttpServletRequestBuilder request) {
        return request.header("HX-Request", "true").with(oidcLogin());
    }

    private PlaceResponse place(String name, double latitude, double longitude, String category) {
        return PlaceResponse.builder()
                .id(UUID.randomUUID())
                .name(name)
                .address(name + " 的地址")
                .latitude(latitude)
                .longitude(longitude)
                .category(category)
                .build();
    }

    private ActivityResponse stop(String name, int day, int order) {
        return ActivityResponse.builder()
                .id(UUID.randomUUID())
                .tripId(tripId)
                .place(place(name, 35.7 + order / 100.0, 139.7 + order / 100.0, null))
                .day(day)
                .sortOrder(order)
                .transportMode(TransportMode.WALKING)
                .build();
    }

    /** The trip as someone who can only look sees it. */
    private void asViewer() {
        TripResponse.MemberSummary viewer = TripResponse.MemberSummary.builder()
                .userId(userId)
                .nickname("Test User")
                .role(Role.VIEWER)
                .build();
        testTrip.setMembers(List.of(viewer));
    }

    private void tripWithStops(ActivityResponse... stops) {
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        when(activityService.getActivitiesByTrip(tripId, userId)).thenReturn(new ArrayList<>(List.of(stops)));
        for (ActivityResponse stop : stops) {
            when(activityService.getActivity(tripId, stop.getId(), userId)).thenReturn(stop);
        }
    }

    private RouteViewHelper.Route routeOf(MvcResult result) {
        return (RouteViewHelper.Route) result.getModelAndView().getModel().get("route");
    }

    @Nested
    @DisplayName("GET /activities")
    class ListTests {

        @Test
        @DisplayName("an open page asking again (X-WeGo-Refresh) gets the day it shows and the tabs, not a page")
        void list_refresh() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0), stop("明治神宮", 2, 0));

            ResultActions result = mockMvc.perform(get(base() + "/activities?day=2").with(oidcLogin())
                            .header("X-WeGo-Refresh", "1"))
                    .andExpect(status().isOk())
                    .andExpect(view().name(ActivityWebController.DAY_UPDATE_FRAGMENT));

            assertThat(body(result))
                    .contains("id=\"route-day\"", "data-day=\"2\"", "明治神宮")
                    .contains("data-live-area=\"route trip\"", "data-live-href=\"" + base() + "/activities?day=2\"")
                    // the tabs carry the counts of every day
                    .contains("id=\"route-tabs\"", "hx-swap-oob=\"true\"")
                    .doesNotContain("<html", "淺草寺");
        }

        @Test
        @DisplayName("the route page, rebuilt: day tabs with their counts, the first day's stops, the sheet closed")
        void list_shouldRenderTheDay() throws Exception {
            ActivityResponse temple = stop("淺草寺", 1, 0);
            temple.setStartTime(LocalTime.of(9, 30));
            temple.setDurationMinutes(90);
            ActivityResponse tower = stop("晴空塔", 1, 1);
            tripWithStops(temple, tower, stop("明治神宮", 2, 0));

            ResultActions result = mockMvc.perform(get(base() + "/activities").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "activities"))
                    .andExpect(model().attributeExists("trip", "route", "canEdit", "canSort", "tripBase"))
                    .andExpect(model().attribute("canEdit", true))
                    .andExpect(model().attribute("tripBase", base()));
            String page = body(result);

            RouteViewHelper.Route route = routeOf(result.andReturn());
            assertThat(route.tabs()).hasSize(4);
            assertThat(route.tabs()).extracting(RouteViewHelper.DayTab::stops).containsExactly(2, 1, 0, 0);
            assertThat(route.day().day()).isEqualTo(1);

            assertThat(page)
                    .contains("data-page=\"route\"")
                    .contains("id=\"route-tabs\"", "role=\"tablist\"", "id=\"route-tab-1\"", "id=\"route-tab-4\"")
                    .contains("href=\"" + base() + "/activities?day=2\"")
                    .contains("id=\"route-day\"", "data-day=\"1\"", "aria-labelledby=\"route-tab-1\"")
                    .contains("第 1 天", "2 站", "淺草寺", "晴空塔", ">09:30<", "停留 90 分", "還沒排時間")
                    .doesNotContain("明治神宮")
                    // a stop opens in the sheet, at its own address
                    .contains("href=\"" + base() + "/activities/" + temple.getId() + "\" data-sheet-link=\"true\"")
                    .contains("href=\"" + base() + "/activities/new?day=1\"")
                    // the sheet is on the page, closed
                    .contains("id=\"route-sheet\"")
                    .doesNotContain("open=\"open\"", "hx-swap-oob")
                    // a rebuilt page loads none of the old scripts and libraries
                    .doesNotContain("sortable-reorder", "route-optimizer",
                            "activity-list.js", "activity-form.js", "onclick=");
        }

        @Test
        @DisplayName("?day=2 shows the second day; a day past the end or not a number is brought back into the trip")
        void list_dayParameter() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0), stop("明治神宮", 2, 0));

            String second = body(mockMvc.perform(get(base() + "/activities").param("day", "2").with(oidcLogin()))
                    .andExpect(status().isOk()));
            assertThat(second).contains("data-day=\"2\"", "明治神宮", "第 2 天").doesNotContain("淺草寺");
            assertThat(second).containsPattern("id=\"route-tab-2\"[^>]*aria-selected=\"true\"");

            assertThat(body(mockMvc.perform(get(base() + "/activities").param("day", "99").with(oidcLogin()))))
                    .contains("data-day=\"4\"");
            assertThat(body(mockMvc.perform(get(base() + "/activities").param("day", "0").with(oidcLogin()))))
                    .contains("data-day=\"1\"");
            assertThat(body(mockMvc.perform(get(base() + "/activities").param("day", "abc").with(oidcLogin()))
                    .andExpect(status().isOk())))
                    .contains("data-day=\"1\"");
        }

        @Test
        @DisplayName("without ?day during the trip - today's day, and its tab says 今天")
        void list_duringTheTrip_showsToday() throws Exception {
            testTrip.setStartDate(LocalDate.now(TAIPEI).minusDays(1));
            testTrip.setEndDate(LocalDate.now(TAIPEI).plusDays(2));
            tripWithStops(stop("淺草寺", 1, 0), stop("明治神宮", 2, 0));

            String page = body(mockMvc.perform(get(base() + "/activities").with(oidcLogin())).andExpect(status().isOk()));

            assertThat(page).contains("data-day=\"2\"", "明治神宮", "今天");
        }

        @Test
        @DisplayName("with htmx (the day tabs) - the day alone")
        void list_htmx_shouldReturnTheDayAlone() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0), stop("明治神宮", 2, 0));

            String fragment = body(mockMvc.perform(htmx(get(base() + "/activities")).param("day", "2"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: day")));

            assertThat(fragment)
                    .contains("id=\"route-day\"", "data-day=\"2\"", "明治神宮")
                    .doesNotContain("<html", "data-testid=\"app-shell\"", "id=\"route-tabs\"");
        }

        @Test
        @DisplayName("an editor can change the order of a day with two stops or more; one stop has no handle")
        void list_sortable() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0), stop("晴空塔", 1, 1), stop("明治神宮", 2, 0));

            String first = body(mockMvc.perform(get(base() + "/activities").param("day", "1").with(oidcLogin())));
            assertThat(first)
                    .contains("<wego-sortable", "data-reorder=\"" + base() + "/activities/reorder\"", "data-unit=\"站\"")
                    .contains("data-sortable-handle", "aria-label=\"調整順序：淺草寺\"", "aria-label=\"上移：晴空塔\"");

            String second = body(mockMvc.perform(get(base() + "/activities").param("day", "2").with(oidcLogin())));
            assertThat(second).contains("明治神宮").doesNotContain("<wego-sortable", "data-sortable-handle");
        }

        @Test
        @DisplayName("the way to a stop is shown on the row before it; a straight-line estimate is marked 估算")
        void list_legs() throws Exception {
            ActivityResponse temple = stop("淺草寺", 1, 0);
            ActivityResponse tower = stop("晴空塔", 1, 1);
            tower.setTransportMode(TransportMode.WALKING);
            tower.setTransportDurationMinutes(18);
            tower.setTransportDistanceMeters(1400);
            tower.setTransportSource(TransportSource.HAVERSINE);
            ActivityResponse park = stop("上野公園", 1, 2);
            park.setTransportMode(TransportMode.TRANSIT);
            park.setTransportDurationMinutes(25);
            park.setTransportSource(TransportSource.GOOGLE_API);
            tripWithStops(temple, tower, park);

            String page = body(mockMvc.perform(get(base() + "/activities").with(oidcLogin())));

            assertThat(page)
                    .contains("步行 18 分，1.4 km", "大眾運輸 25 分", "data-mode=\"walk\"", "data-mode=\"train\"")
                    .containsOnlyOnce(">估算<");
            assertThat(page.indexOf("步行 18 分")).isBetween(page.indexOf("淺草寺"), page.indexOf("晴空塔"));
            assertThat(page.indexOf("大眾運輸 25 分")).isBetween(page.indexOf("晴空塔"), page.indexOf("上野公園"));
        }

        @Test
        @DisplayName("the map: its box outside the day, where its file is, and each stop's position on its row")
        void list_map() throws Exception {
            ActivityResponse typed = stop("巷口的麵店", 1, 1);
            typed.setPlace(place("巷口的麵店", 0, 0, null));
            tripWithStops(stop("淺草寺", 1, 0), typed);

            String page = body(mockMvc.perform(get(base() + "/activities").with(oidcLogin())));

            assertThat(page)
                    .contains("<meta name=\"wego-module-map\" content=\"/js/dist/map")
                    .contains("id=\"route-map\"", "data-map-canvas", "data-testid=\"route-map-toggle\"")
                    .containsOnlyOnce("data-lat=\"35.7\"")
                    .containsOnlyOnce("data-lng=\"139.7\"");
            // Outside what a change of day replaces, so the map is not made again each time
            assertThat(page.indexOf("id=\"route-map\"")).isLessThan(page.indexOf("id=\"route-day\""));

            String day = body(mockMvc.perform(get(base() + "/activities").param("day", "1")
                    .header("HX-Request", "true").with(oidcLogin())));
            assertThat(day).contains("data-lat=\"35.7\"").doesNotContain("id=\"route-map\"");
        }

        @Test
        @DisplayName("tools: a shorter order from three stops on, recalculating from two stops in the trip")
        void list_tools() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0), stop("晴空塔", 1, 1), stop("上野公園", 1, 2), stop("明治神宮", 2, 0));

            String first = body(mockMvc.perform(get(base() + "/activities").param("day", "1").with(oidcLogin())));
            assertThat(first)
                    .contains("href=\"" + base() + "/activities/optimize?day=1\"", "data-testid=\"route-shorter\"")
                    .contains("hx-post=\"" + base() + "/recalculate-transport\"", "hx-confirm=\"重新計算交通時間？\"")
                    .contains("name=\"day\" value=\"1\"");

            String second = body(mockMvc.perform(get(base() + "/activities").param("day", "2").with(oidcLogin())));
            assertThat(second).contains("route-recalculate").doesNotContain("route-shorter");

            String third = body(mockMvc.perform(get(base() + "/activities").param("day", "3").with(oidcLogin())));
            assertThat(third).doesNotContain("route-recalculate", "route-shorter", "route-tools");
        }

        @Test
        @DisplayName("a day without stops says so and offers the first one")
        void list_emptyDay() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0));

            String page = body(mockMvc.perform(get(base() + "/activities").param("day", "3").with(oidcLogin())));

            assertThat(page)
                    .contains("data-testid=\"empty-state\"", "這天還沒排景點", "還沒排")
                    .contains("data-testid=\"route-add-first\"", "href=\"" + base() + "/activities/new?day=3\"")
                    .doesNotContain("data-testid=\"route-add\"", "data-testid=\"route-list\"");
        }

        @Test
        @DisplayName("as a viewer - the stops, and nothing that changes them")
        void list_viewer_shouldOfferNoChanges() throws Exception {
            asViewer();
            tripWithStops(stop("淺草寺", 1, 0), stop("晴空塔", 1, 1), stop("上野公園", 1, 2));

            String page = body(mockMvc.perform(get(base() + "/activities").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(model().attribute("canEdit", false))
                    .andExpect(model().attribute("canSort", false)));

            assertThat(page)
                    .contains("淺草寺", "data-testid=\"route-stop\"")
                    .doesNotContain("route-add", "/activities/new", "<wego-sortable", "data-sortable-handle",
                            "route-shorter", "route-recalculate", "hx-post");

            String empty = body(mockMvc.perform(get(base() + "/activities").param("day", "2").with(oidcLogin())));
            assertThat(empty).contains("這天還沒排景點", "行程的編輯者排了站點之後").doesNotContain("route-add-first");
        }

        @Test
        @DisplayName("the forecast: asked for when the day is within reach and a stop has a position; else a note or nothing")
        void list_weather() throws Exception {
            testTrip.setStartDate(LocalDate.now(TAIPEI).plusDays(3));
            testTrip.setEndDate(LocalDate.now(TAIPEI).plusDays(6));
            ActivityResponse typed = stop("巷口的麵店", 4, 0);
            typed.setPlace(place("巷口的麵店", 0, 0, "restaurant"));
            tripWithStops(stop("淺草寺", 1, 0), stop("明治神宮", 3, 0), typed);

            String near = body(mockMvc.perform(get(base() + "/activities").param("day", "1").with(oidcLogin())));
            assertThat(near)
                    .contains("id=\"route-weather\"", "hx-get=\"" + base() + "/activities/weather?day=1\"", "hx-trigger=\"load\"")
                    .doesNotContain("route-weather-note");

            String far = body(mockMvc.perform(get(base() + "/activities").param("day", "3").with(oidcLogin())));
            assertThat(far).contains("route-weather-note", "出發前 5 天內").doesNotContain("id=\"route-weather\"");

            String nowhere = body(mockMvc.perform(get(base() + "/activities").param("day", "4").with(oidcLogin())));
            assertThat(nowhere).doesNotContain("id=\"route-weather\"", "route-weather-note");
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list with a message")
        void list_tripNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(base() + "/activities").with(oidcLogin()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }

        @Test
        @DisplayName("not signed in - redirected")
        void list_notAuthenticated_shouldRedirect() throws Exception {
            mockMvc.perform(get(base() + "/activities")).andExpect(status().is3xxRedirection());
        }
    }

    @Nested
    @DisplayName("GET /activities/new")
    class NewTests {

        @Test
        @DisplayName("with htmx - the form alone, for the sheet, on the day the page was showing")
        void new_htmx_shouldReturnFormFragment() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0));

            String fragment = body(mockMvc.perform(htmx(get(base() + "/activities/new")).param("day", "2"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: stop-form")));

            assertThat(fragment)
                    .contains("data-sheet-title=\"新增一站\"")
                    .contains("action=\"" + base() + "/activities\"", "hx-post=\"" + base() + "/activities\"",
                            "hx-target=\"#route-sheet-body\"")
                    .contains("name=\"placeName\"", "name=\"address\"", "name=\"placeId\"", "name=\"latitude\"",
                            "name=\"longitude\"", "name=\"type\"", "name=\"activityDate\"", "name=\"startTime\"",
                            "name=\"durationMinutes\"", "name=\"transportMode\"", "name=\"manualTransportMinutes\"",
                            "name=\"notes\"", "name=\"_csrf\"")
                    .contains("type=\"time\"", ">加入路線<")
                    // the second day is chosen, and a new stop is an attraction on foot
                    .containsPattern("<option value=\"" + start.plusDays(1) + "\"[^>]*selected")
                    .containsPattern("value=\"ATTRACTION\"[^>]*checked")
                    .containsPattern("<option value=\"WALKING\"[^>]*selected")
                    // places are looked up around the trip's first stop with a position
                    .contains("data-search-lat=\"35.7\"", "data-search-lng=\"139.7\"")
                    .doesNotContain("<html", "data-testid=\"app-shell\"", "stop-copied");
        }

        @Test
        @DisplayName("opened directly - the route page of that day with the form in the open sheet")
        void new_direct_shouldReturnPageWithOpenSheet() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0), stop("明治神宮", 2, 0));

            String page = body(mockMvc.perform(get(base() + "/activities/new").param("day", "2").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "activities")));

            assertThat(page)
                    .contains("data-day=\"2\"", "明治神宮")
                    .contains("open=\"open\"", "data-close-href=\"" + base() + "/activities?day=2\"")
                    .contains(">新增一站</h2>", "id=\"stop-form\"", "data-testid=\"stop-cancel\"");
        }

        @Test
        @DisplayName("a trip without a stop that has a position - places are looked up around Taipei")
        void new_noPosition_searchesAroundTaipei() throws Exception {
            tripWithStops();

            String fragment = body(mockMvc.perform(htmx(get(base() + "/activities/new"))).andExpect(status().isOk()));

            assertThat(fragment).contains("data-search-lat=\"25.033\"", "data-search-lng=\"121.5654\"");
        }

        @Test
        @DisplayName("as a viewer - sent back to the list and told why")
        void new_viewer_shouldReturn403() throws Exception {
            asViewer();
            tripWithStops();

            mockMvc.perform(htmx(get(base() + "/activities/new"))).andExpect(sentBack(base() + "/activities", BaseWebController.VIEW_ONLY));
        }

        @Test
        @DisplayName("a trip that cannot be opened - back to the trip list")
        void new_tripNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get(base() + "/activities/new").with(oidcLogin()))
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }
    }

    @Nested
    @DisplayName("POST /activities")
    class CreateTests {

        private MockHttpServletRequestBuilder validForm(MockHttpServletRequestBuilder request) {
            return request
                    .param("placeName", "  淺草寺  ")
                    .param("address", "東京都台東區淺草 2-3-1")
                    .param("placeId", "ChIJ8T1GpMGOGGARDYGSgpooDWw")
                    .param("latitude", "35.7148")
                    .param("longitude", "139.7967")
                    .param("type", "ATTRACTION")
                    .param("activityDate", start.plusDays(1).toString())
                    .param("startTime", "09:30")
                    .param("durationMinutes", "90")
                    .param("notes", "  帶零錢  ")
                    .param("transportMode", "TRANSIT")
                    .param("manualTransportMinutes", "")
                    .with(csrf());
        }

        @Test
        @DisplayName("with htmx - saves, answers with the stop's day and the tabs, and closes the sheet")
        void create_htmx_shouldReturnTheDayAndCloseSheet() throws Exception {
            UUID placeUuid = UUID.randomUUID();
            ActivityResponse saved = stop("淺草寺", 2, 0);
            tripWithStops(saved);
            when(placeService.findOrCreate(any(), any(), any(), any(), any(), any())).thenReturn(placeUuid);
            when(activityService.createActivity(eq(tripId), any(), eq(userId))).thenReturn(saved);

            ResultActions result = mockMvc.perform(validForm(htmx(post(base() + "/activities"))))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: day-update"))
                    .andExpect(header().string("HX-Retarget", "#route-day"))
                    .andExpect(header().string("HX-Reswap", "outerHTML"));
            String fragment = body(result);

            assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已加入路線");
            assertThat(fragment)
                    .contains("id=\"route-day\"", "data-day=\"2\"", "淺草寺")
                    // the tabs carry the new counts to their own place
                    .contains("id=\"route-tabs-box\" hx-swap-oob=\"true\"")
                    .doesNotContain("<html");

            verify(placeService).findOrCreate("ChIJ8T1GpMGOGGARDYGSgpooDWw", "淺草寺", "東京都台東區淺草 2-3-1",
                    35.7148, 139.7967, "ATTRACTION");
            ArgumentCaptor<CreateActivityRequest> request = ArgumentCaptor.forClass(CreateActivityRequest.class);
            verify(activityService).createActivity(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getPlaceId()).isEqualTo(placeUuid);
            assertThat(request.getValue().getDay()).isEqualTo(2);
            assertThat(request.getValue().getStartTime()).isEqualTo(LocalTime.of(9, 30));
            assertThat(request.getValue().getDurationMinutes()).isEqualTo(90);
            assertThat(request.getValue().getNote()).isEqualTo("帶零錢");
            assertThat(request.getValue().getTransportMode()).isEqualTo(TransportMode.TRANSIT);
            assertThat(request.getValue().getManualTransportMinutes()).isNull();
        }

        @Test
        @DisplayName("without htmx - saves and redirects to the stop's day with a message")
        void create_form_shouldRedirect() throws Exception {
            ActivityResponse saved = stop("淺草寺", 2, 0);
            tripWithStops(saved);
            when(placeService.findOrCreate(any(), any(), any(), any(), any(), any())).thenReturn(UUID.randomUUID());
            when(activityService.createActivity(eq(tripId), any(), eq(userId))).thenReturn(saved);

            mockMvc.perform(validForm(post(base() + "/activities").with(oidcLogin())))
                    .andExpect(redirectedUrl(base() + "/activities?day=2"))
                    .andExpect(flash().attribute("success", "已加入路線"));
        }

        @Test
        @DisplayName("only a name and a day (what a person fills in first) - saved without a time, on foot")
        void create_minimal() throws Exception {
            ActivityResponse saved = stop("巷口的麵店", 1, 0);
            tripWithStops(saved);
            when(placeService.findOrCreate(any(), any(), any(), any(), any(), any())).thenReturn(UUID.randomUUID());
            when(activityService.createActivity(eq(tripId), any(), eq(userId))).thenReturn(saved);

            mockMvc.perform(htmx(post(base() + "/activities"))
                            .param("placeName", "巷口的麵店")
                            .param("address", "").param("placeId", "").param("latitude", "").param("longitude", "")
                            .param("type", "RESTAURANT")
                            .param("activityDate", start.toString())
                            .param("startTime", "").param("durationMinutes", "").param("notes", "")
                            .param("transportMode", "WALKING").param("manualTransportMinutes", "")
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: day-update"));

            verify(placeService).findOrCreate("", "巷口的麵店", null, null, null, "RESTAURANT");
            ArgumentCaptor<CreateActivityRequest> request = ArgumentCaptor.forClass(CreateActivityRequest.class);
            verify(activityService).createActivity(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getDay()).isEqualTo(1);
            assertThat(request.getValue().getStartTime()).isNull();
            assertThat(request.getValue().getDurationMinutes()).isNull();
            assertThat(request.getValue().getNote()).isNull();
        }

        @Test
        @DisplayName("without a name, htmx - 200 with the form again; what was typed is kept, nothing is saved")
        void create_blankName_shouldReturnForm() throws Exception {
            tripWithStops();

            String blank = body(mockMvc.perform(htmx(post(base() + "/activities"))
                            .param("placeName", " ")
                            .param("activityDate", start.plusDays(1).toString())
                            .param("notes", "帶零錢")
                            .param("transportMode", "DRIVING")
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: stop-form"))
                    .andExpect(header().doesNotExist("HX-Trigger")));
            assertThat(blank)
                    .contains("id=\"stop-form\"", "寫下要去的地方", "aria-invalid=\"true\"", "role=\"alert\"")
                    .contains("帶零錢")
                    .containsPattern("<option value=\"" + start.plusDays(1) + "\"[^>]*selected")
                    .containsPattern("<option value=\"DRIVING\"[^>]*selected");
            verify(placeService, never()).findOrCreate(any(), any(), any(), any(), any(), any());
            verify(activityService, never()).createActivity(any(), any(), any());
        }

        @Test
        @DisplayName("without a name, without htmx - the page with the form open and the error")
        void create_blankName_form_shouldReturnPage() throws Exception {
            tripWithStops(stop("明治神宮", 2, 0));

            String page = body(mockMvc.perform(post(base() + "/activities").with(oidcLogin())
                            .param("placeName", "")
                            .param("activityDate", start.plusDays(1).toString())
                            .param("transportMode", "WALKING")
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/list")));

            assertThat(page).contains("open=\"open\"", "寫下要去的地方", "data-day=\"2\"", "明治神宮");
        }

        @Test
        @DisplayName("a day outside the trip, a flight without a time, a time that is not one - each says so at its field")
        void create_invalid_shouldSayWhatToDo() throws Exception {
            tripWithStops();

            String outside = body(mockMvc.perform(htmx(post(base() + "/activities"))
                    .param("placeName", "淺草寺").param("activityDate", start.plusDays(9).toString())
                    .param("transportMode", "WALKING").with(csrf())).andExpect(status().isOk()));
            assertThat(outside).contains("請選行程期間內的一天。");

            String noDay = body(mockMvc.perform(htmx(post(base() + "/activities"))
                    .param("placeName", "淺草寺").param("activityDate", "")
                    .param("transportMode", "WALKING").with(csrf())).andExpect(status().isOk()));
            assertThat(noDay).contains("選這一站排在哪一天。");

            String flight = body(mockMvc.perform(htmx(post(base() + "/activities"))
                    .param("placeName", "成田機場").param("activityDate", start.toString())
                    .param("transportMode", "FLIGHT").param("manualTransportMinutes", "").with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(flight).contains("飛機和高鐵查不到路線，請填預估的交通時間（分鐘）。")
                    .containsPattern("<option value=\"FLIGHT\"[^>]*selected");

            String time = body(mockMvc.perform(htmx(post(base() + "/activities"))
                    .param("placeName", "淺草寺").param("activityDate", start.toString())
                    .param("startTime", "早上").param("durationMinutes", "很久")
                    .param("transportMode", "WALKING").with(csrf())).andExpect(status().isOk()));
            assertThat(time).contains("時間請用 24 小時制填寫，例如 09:30。", "這一欄請填數字。");

            String tooLong = body(mockMvc.perform(htmx(post(base() + "/activities"))
                    .param("placeName", "淺".repeat(201)).param("activityDate", start.toString())
                    .param("durationMinutes", "2000").param("transportMode", "WALKING").with(csrf()))
                    .andExpect(status().isOk()));
            assertThat(tooLong).contains("地點名稱最多 200 個字", "停留時間請填 0 到 1440 分鐘。");

            verify(activityService, never()).createActivity(any(), any(), any());
        }

        @Test
        @DisplayName("a flight with a time - saved with the time typed")
        void create_flightWithTime() throws Exception {
            ActivityResponse saved = stop("成田機場", 1, 0);
            tripWithStops(saved);
            when(placeService.findOrCreate(any(), any(), any(), any(), any(), any())).thenReturn(UUID.randomUUID());
            when(activityService.createActivity(eq(tripId), any(), eq(userId))).thenReturn(saved);

            mockMvc.perform(htmx(post(base() + "/activities"))
                    .param("placeName", "成田機場").param("activityDate", start.toString())
                    .param("type", "TRANSPORT").param("transportMode", "FLIGHT")
                    .param("manualTransportMinutes", "210").with(csrf())).andExpect(status().isOk());

            ArgumentCaptor<CreateActivityRequest> request = ArgumentCaptor.forClass(CreateActivityRequest.class);
            verify(activityService).createActivity(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getTransportMode()).isEqualTo(TransportMode.FLIGHT);
            assertThat(request.getValue().getManualTransportMinutes()).isEqualTo(210);
        }

        @Test
        @DisplayName("as a viewer - sent back to the list and told why, nothing is saved")
        void create_viewer_shouldReturn403() throws Exception {
            asViewer();
            tripWithStops();

            mockMvc.perform(validForm(htmx(post(base() + "/activities")))).andExpect(sentBack(base() + "/activities", BaseWebController.VIEW_ONLY));

            verify(activityService, never()).createActivity(any(), any(), any());
        }

        @Test
        @DisplayName("without a CSRF token - 403, nothing is saved")
        void create_noCsrf_shouldReturn403() throws Exception {
            tripWithStops();

            mockMvc.perform(htmx(post(base() + "/activities")).param("placeName", "淺草寺")
                    .param("activityDate", start.toString())).andExpect(status().isForbidden());

            verify(activityService, never()).createActivity(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("GET /activities/{id}")
    class DetailTests {

        private ActivityResponse temple;
        private ActivityResponse tower;

        @BeforeEach
        void stops() {
            temple = stop("淺草寺", 2, 0);
            temple.setPlace(place("淺草寺", 35.7148, 139.7967, "restaurant"));
            temple.setStartTime(LocalTime.of(10, 30));
            temple.setEndTime(LocalTime.of(12, 0));
            temple.setDurationMinutes(90);
            temple.setNote("帶零錢");
            tower = stop("晴空塔", 2, 1);
            tower.setTransportDurationMinutes(40);
            tower.setTransportDistanceMeters(3100);
            tower.setTransportSource(TransportSource.HAVERSINE);
            tower.setTransportWarning(TransportWarning.UNREALISTIC_WALKING);
        }

        @Test
        @DisplayName("with htmx - the stop alone: what, when, the way to the next stop, its expenses, and what an editor can do")
        void detail_htmx_shouldReturnFragment() throws Exception {
            tripWithStops(temple, tower);
            UUID expenseId = UUID.randomUUID();
            when(expenseService.getExpensesByActivity(tripId, temple.getId(), userId)).thenReturn(List.of(
                    ExpenseResponse.builder().id(expenseId).description("香油錢").amount(new BigDecimal("500"))
                            .currency("JPY").category("OTHER").build()));

            String stopBase = base() + "/activities/" + temple.getId();
            String fragment = body(mockMvc.perform(htmx(get(stopBase)))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: detail")));

            assertThat(fragment)
                    .contains("data-sheet-title=\"淺草寺\"", "餐飲", "淺草寺 的地址")
                    .contains("第 2 天", "10:30 到 12:00", "停留 90 分", "帶零錢")
                    .contains("晴空塔", "步行 40 分，3.1 km", ">估算<", "步行距離較長")
                    .contains("https://www.google.com/maps/search/?api=1&amp;query=35.7148,139.7967", "rel=\"noopener noreferrer\"")
                    .contains("香油錢", "¥500", "href=\"" + base() + "/expenses/" + expenseId + "\"")
                    .contains("href=\"" + base() + "/expenses/create?activityId=" + temple.getId() + "\"")
                    .contains("href=\"" + stopBase + "/edit\" data-sheet-link", "href=\"" + stopBase + "/duplicate\" data-sheet-link")
                    .contains("hx-post=\"" + stopBase + "/delete\"", "hx-confirm=\"刪除這一站？\"", "data-confirm-danger")
                    .doesNotContain("<html", "data-testid=\"app-shell\"");
        }

        @Test
        @DisplayName("opened directly - the route page of the stop's day with the stop in the open sheet")
        void detail_direct_shouldReturnPageWithOpenSheet() throws Exception {
            tripWithStops(stop("明治神宮", 1, 0), temple, tower);
            when(expenseService.getExpensesByActivity(tripId, tower.getId(), userId)).thenReturn(List.of());

            String page = body(mockMvc.perform(get(base() + "/activities/" + tower.getId()).with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "activities")));

            assertThat(page)
                    .contains("data-day=\"2\"", "open=\"open\"", "data-close-href=\"" + base() + "/activities?day=2\"")
                    .contains(">晴空塔</h2>", "data-testid=\"stop-detail\"", "還沒排時間", "還沒有記在這一站的花費。")
                    // the last stop of the day has no next one
                    .doesNotContain("data-testid=\"stop-next\"");
        }

        @Test
        @DisplayName("as a viewer - the stop, and nothing that changes it")
        void detail_viewer() throws Exception {
            asViewer();
            tripWithStops(temple, tower);
            when(expenseService.getExpensesByActivity(tripId, temple.getId(), userId)).thenReturn(List.of());

            String fragment = body(mockMvc.perform(htmx(get(base() + "/activities/" + temple.getId())))
                    .andExpect(status().isOk()));

            assertThat(fragment).contains("淺草寺 的地址", "帶零錢")
                    .doesNotContain("stop-edit", "stop-duplicate", "stop-delete", "stop-expense-add", "hx-post");
        }

        @Test
        @DisplayName("a stop that does not exist, or one of another trip - 404")
        void detail_notFound() throws Exception {
            tripWithStops(temple);
            UUID missing = UUID.randomUUID();
            when(activityService.getActivity(tripId, missing, userId))
                    .thenThrow(new ResourceNotFoundException("Activity", missing.toString()));
            mockMvc.perform(htmx(get(base() + "/activities/" + missing))).andExpect(status().isNotFound());

            ActivityResponse elsewhere = stop("別人的行程", 1, 0);
            elsewhere.setTripId(UUID.randomUUID());
            when(activityService.getActivity(tripId, elsewhere.getId(), userId))
                    .thenThrow(new ResourceNotFoundException("Activity", elsewhere.getId().toString()));
            mockMvc.perform(htmx(get(base() + "/activities/" + elsewhere.getId()))).andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("no right to see the stop - 403")
        void detail_forbidden() throws Exception {
            tripWithStops();
            UUID secret = UUID.randomUUID();
            when(activityService.getActivity(tripId, secret, userId)).thenThrow(new ForbiddenException("activity", "view"));

            mockMvc.perform(htmx(get(base() + "/activities/" + secret))).andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("GET /activities/{id}/edit and /duplicate")
    class EditFormTests {

        private ActivityResponse flight;

        @BeforeEach
        void stops() {
            flight = stop("成田機場", 3, 0);
            flight.setPlace(place("成田機場", 35.7720, 140.3929, "airport"));
            flight.getPlace().setGooglePlaceId("ChIJnarita");
            flight.setStartTime(LocalTime.of(14, 5));
            flight.setDurationMinutes(120);
            flight.setNote("第二航廈");
            flight.setTransportMode(TransportMode.FLIGHT);
            flight.setTransportDurationMinutes(210);
            flight.setTransportSource(TransportSource.MANUAL);
        }

        @Test
        @DisplayName("edit with htmx - the form filled in with the stop, posting to the stop")
        void edit_htmx_shouldReturnFilledForm() throws Exception {
            tripWithStops(flight);

            String stopBase = base() + "/activities/" + flight.getId();
            String fragment = body(mockMvc.perform(htmx(get(stopBase + "/edit")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: stop-form")));

            assertThat(fragment)
                    .contains("data-sheet-title=\"編輯這一站\"", "action=\"" + stopBase + "\"", "hx-post=\"" + stopBase + "\"")
                    .contains("value=\"成田機場\"", "value=\"成田機場 的地址\"", "value=\"ChIJnarita\"", "value=\"35.772\"")
                    .contains("value=\"14:05\"", "value=\"120\"", "value=\"210\"", "第二航廈", ">儲存<")
                    .containsPattern("value=\"TRANSPORT\"[^>]*checked")
                    .containsPattern("<option value=\"" + start.plusDays(2) + "\"[^>]*selected")
                    .containsPattern("<option value=\"FLIGHT\"[^>]*selected")
                    .doesNotContain("stop-copied", ">加入路線<");
        }

        @Test
        @DisplayName("edit opened directly - the route page of the stop's day with the form in the open sheet")
        void edit_direct_shouldReturnPageWithOpenSheet() throws Exception {
            tripWithStops(flight);

            String page = body(mockMvc.perform(get(base() + "/activities/" + flight.getId() + "/edit").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/list")));

            assertThat(page).contains("data-day=\"3\"", "open=\"open\"", ">編輯這一站</h2>",
                    "data-close-href=\"" + base() + "/activities?day=3\"");
        }

        @Test
        @DisplayName("edit a stop whose time was looked up - the travel time field is empty")
        void edit_calculatedTime_isNotManual() throws Exception {
            flight.setTransportMode(TransportMode.TRANSIT);
            flight.setTransportSource(TransportSource.GOOGLE_API);
            tripWithStops(flight);

            String fragment = body(mockMvc.perform(htmx(get(base() + "/activities/" + flight.getId() + "/edit"))));

            assertThat(fragment).doesNotContain("value=\"210\"").containsPattern("<option value=\"TRANSIT\"[^>]*selected");
        }

        @Test
        @DisplayName("duplicate with htmx - the form filled in like the stop, adding a new one")
        void duplicate_htmx_shouldReturnFilledCreateForm() throws Exception {
            tripWithStops(flight);

            String fragment = body(mockMvc.perform(htmx(get(base() + "/activities/" + flight.getId() + "/duplicate")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: stop-form")));

            assertThat(fragment)
                    .contains("data-sheet-title=\"新增一站\"", "action=\"" + base() + "/activities\"", "hx-post=\"" + base() + "/activities\"")
                    .contains("data-testid=\"stop-copied\"", "內容照「成田機場」填好了")
                    .contains("value=\"成田機場\"", "value=\"14:05\"", "value=\"210\"", "第二航廈", ">加入路線<")
                    .doesNotContain(">儲存<");
            verify(activityService, never()).createActivity(any(), any(), any());
        }

        @Test
        @DisplayName("duplicate opened directly - the page with the form open")
        void duplicate_direct() throws Exception {
            tripWithStops(flight);

            String page = body(mockMvc.perform(get(base() + "/activities/" + flight.getId() + "/duplicate").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/list")));

            assertThat(page).contains("open=\"open\"", "data-day=\"3\"", "內容照「成田機場」填好了");
        }

        @Test
        @DisplayName("as a viewer - sent back to the list and told why for both")
        void viewer_shouldReturn403() throws Exception {
            asViewer();
            tripWithStops(flight);

            mockMvc.perform(htmx(get(base() + "/activities/" + flight.getId() + "/edit"))).andExpect(sentBack(base() + "/activities", BaseWebController.VIEW_ONLY));
            mockMvc.perform(htmx(get(base() + "/activities/" + flight.getId() + "/duplicate"))).andExpect(sentBack(base() + "/activities", BaseWebController.VIEW_ONLY));
        }

        @Test
        @DisplayName("a stop that does not exist - 404 for both")
        void notFound_shouldReturn404() throws Exception {
            tripWithStops();
            UUID missing = UUID.randomUUID();
            when(activityService.getActivity(tripId, missing, userId))
                    .thenThrow(new ResourceNotFoundException("Activity", missing.toString()));

            mockMvc.perform(htmx(get(base() + "/activities/" + missing + "/edit"))).andExpect(status().isNotFound());
            mockMvc.perform(htmx(get(base() + "/activities/" + missing + "/duplicate"))).andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("POST /activities/{id}")
    class UpdateTests {

        private ActivityResponse temple;

        @BeforeEach
        void stops() {
            temple = stop("淺草寺", 1, 0);
            temple.setStartTime(LocalTime.of(9, 30));
            temple.setDurationMinutes(90);
        }

        private MockHttpServletRequestBuilder unchangedPlace(MockHttpServletRequestBuilder request) {
            return request
                    .param("placeName", "淺草寺")
                    .param("address", "淺草寺 的地址")
                    .param("placeId", "")
                    .param("latitude", String.valueOf(temple.getPlace().getLatitude()))
                    .param("longitude", String.valueOf(temple.getPlace().getLongitude()))
                    .param("type", "ATTRACTION")
                    .with(csrf());
        }

        @Test
        @DisplayName("with htmx - saves to the new day; the place stays the same place; an emptied time and duration are cleared")
        void update_htmx_shouldSaveAndCloseSheet() throws Exception {
            tripWithStops(temple);

            ResultActions result = mockMvc.perform(unchangedPlace(htmx(post(base() + "/activities/" + temple.getId())))
                            .param("activityDate", start.plusDays(2).toString())
                            .param("startTime", "").param("durationMinutes", "")
                            .param("notes", "").param("transportMode", "DRIVING").param("manualTransportMinutes", ""))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: day-update"))
                    .andExpect(header().string("HX-Retarget", "#route-day"));

            assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已儲存這一站");
            assertThat(body(result)).contains("data-day=\"3\"");
            verify(placeService, never()).findOrCreate(any(), any(), any(), any(), any(), any());
            ArgumentCaptor<UpdateActivityRequest> request = ArgumentCaptor.forClass(UpdateActivityRequest.class);
            verify(activityService).updateActivity(eq(temple.getId()), request.capture(), eq(userId));
            assertThat(request.getValue().getPlaceId()).isEqualTo(temple.getPlace().getId());
            assertThat(request.getValue().getDay()).isEqualTo(3);
            assertThat(request.getValue().getStartTime()).isNull();
            assertThat(request.getValue().isClearStartTime()).isTrue();
            assertThat(request.getValue().getDurationMinutes()).isNull();
            assertThat(request.getValue().isClearDuration()).isTrue();
            assertThat(request.getValue().getNote()).isEmpty();
            assertThat(request.getValue().getTransportMode()).isEqualTo(TransportMode.DRIVING);
        }

        @Test
        @DisplayName("a changed name or kind - the place is found or created anew")
        void update_changedPlace_shouldFindOrCreate() throws Exception {
            tripWithStops(temple);
            UUID other = UUID.randomUUID();
            when(placeService.findOrCreate(any(), any(), any(), any(), any(), any())).thenReturn(other);

            mockMvc.perform(unchangedPlace(htmx(post(base() + "/activities/" + temple.getId())))
                            .param("activityDate", start.toString())
                            .param("startTime", "10:00").param("durationMinutes", "60")
                            .param("transportMode", "WALKING")
                            .param("notes", "x"))
                    .andExpect(status().isOk());
            verify(placeService, never()).findOrCreate(any(), any(), any(), any(), any(), any());

            mockMvc.perform(htmx(post(base() + "/activities/" + temple.getId()))
                            .param("placeName", "淺草寺 雷門").param("address", "").param("placeId", "")
                            .param("type", "ATTRACTION").param("activityDate", start.toString())
                            .param("transportMode", "WALKING").with(csrf()))
                    .andExpect(status().isOk());
            verify(placeService).findOrCreate("", "淺草寺 雷門", null, null, null, "ATTRACTION");

            mockMvc.perform(htmx(post(base() + "/activities/" + temple.getId()))
                            .param("placeName", "淺草寺").param("address", "淺草寺 的地址").param("placeId", "")
                            .param("type", "RESTAURANT").param("activityDate", start.toString())
                            .param("transportMode", "WALKING").with(csrf()))
                    .andExpect(status().isOk());
            verify(placeService).findOrCreate("", "淺草寺", "淺草寺 的地址", null, null, "RESTAURANT");

            ArgumentCaptor<UpdateActivityRequest> request = ArgumentCaptor.forClass(UpdateActivityRequest.class);
            verify(activityService, org.mockito.Mockito.times(3)).updateActivity(eq(temple.getId()), request.capture(), eq(userId));
            assertThat(request.getAllValues().get(0).getStartTime()).isEqualTo(LocalTime.of(10, 0));
            assertThat(request.getAllValues().get(0).isClearStartTime()).isFalse();
            assertThat(request.getAllValues().get(2).getPlaceId()).isEqualTo(other);
        }

        @Test
        @DisplayName("without htmx - saves and redirects to the stop's day")
        void update_form_shouldRedirect() throws Exception {
            tripWithStops(temple);

            mockMvc.perform(unchangedPlace(post(base() + "/activities/" + temple.getId()).with(oidcLogin()))
                            .param("activityDate", start.plusDays(1).toString()).param("transportMode", "WALKING"))
                    .andExpect(redirectedUrl(base() + "/activities?day=2"))
                    .andExpect(flash().attribute("success", "已儲存這一站"));
        }

        @Test
        @DisplayName("without a name - 200 with the editing form again, nothing is saved")
        void update_blankName_shouldReturnEditForm() throws Exception {
            tripWithStops(temple);

            String stopBase = base() + "/activities/" + temple.getId();
            String fragment = body(mockMvc.perform(htmx(post(stopBase))
                            .param("placeName", "").param("activityDate", start.toString())
                            .param("transportMode", "WALKING").with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: stop-form")));

            assertThat(fragment).contains("寫下要去的地方", "hx-post=\"" + stopBase + "\"", ">儲存<", "data-sheet-title=\"編輯這一站\"");
            verify(activityService, never()).updateActivity(any(), any(), any());
        }

        @Test
        @DisplayName("as a viewer - sent back to the list and told why; a stop of another trip - 404; nothing is saved")
        void update_notAllowed() throws Exception {
            tripWithStops(temple);
            ActivityResponse elsewhere = stop("別人的行程", 1, 0);
            elsewhere.setTripId(UUID.randomUUID());
            when(activityService.getActivity(tripId, elsewhere.getId(), userId))
                    .thenThrow(new ResourceNotFoundException("Activity", elsewhere.getId().toString()));
            mockMvc.perform(unchangedPlace(htmx(post(base() + "/activities/" + elsewhere.getId())))
                    .param("activityDate", start.toString()).param("transportMode", "WALKING"))
                    .andExpect(status().isNotFound());

            asViewer();
            mockMvc.perform(unchangedPlace(htmx(post(base() + "/activities/" + temple.getId())))
                    .param("activityDate", start.toString()).param("transportMode", "WALKING"))
                    .andExpect(sentBack(base() + "/activities", BaseWebController.VIEW_ONLY));

            verify(activityService, never()).updateActivity(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("POST /activities/{id}/delete")
    class DeleteTests {

        @Test
        @DisplayName("with htmx - deletes, answers with the day the stop was on, closes the sheet")
        void delete_htmx() throws Exception {
            ActivityResponse temple = stop("淺草寺", 2, 0);
            tripWithStops(temple);
            // once deleted, the trip has no stops left
            when(activityService.getActivitiesByTrip(tripId, userId)).thenReturn(List.of());

            ResultActions result = mockMvc.perform(htmx(post(base() + "/activities/" + temple.getId() + "/delete")).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: day-update"))
                    .andExpect(header().string("HX-Retarget", "#route-day"))
                    .andExpect(header().string("HX-Reswap", "outerHTML"));

            assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已刪除這一站");
            assertThat(body(result)).contains("data-day=\"2\"", "這天還沒排景點", "hx-swap-oob=\"true\"");
            verify(activityService).deleteActivity(temple.getId(), userId);
        }

        @Test
        @DisplayName("without htmx - deletes and redirects to the day with a message")
        void delete_form() throws Exception {
            ActivityResponse temple = stop("淺草寺", 2, 0);
            tripWithStops(temple);

            mockMvc.perform(post(base() + "/activities/" + temple.getId() + "/delete").with(oidcLogin()).with(csrf()))
                    .andExpect(redirectedUrl(base() + "/activities?day=2"))
                    .andExpect(flash().attribute("success", "已刪除這一站"));
        }

        @Test
        @DisplayName("no right to edit - 403; a stop that does not exist - 404; a stop of another trip - 404")
        void delete_notAllowed() throws Exception {
            ActivityResponse temple = stop("淺草寺", 2, 0);
            tripWithStops(temple);
            doThrow(new ForbiddenException("activity", "delete")).when(activityService).deleteActivity(temple.getId(), userId);
            mockMvc.perform(htmx(post(base() + "/activities/" + temple.getId() + "/delete")).with(csrf()))
                    .andExpect(status().isForbidden());

            UUID missing = UUID.randomUUID();
            when(activityService.getActivity(tripId, missing, userId))
                    .thenThrow(new ResourceNotFoundException("Activity", missing.toString()));
            mockMvc.perform(htmx(post(base() + "/activities/" + missing + "/delete")).with(csrf()))
                    .andExpect(status().isNotFound());

            ActivityResponse elsewhere = stop("別人的行程", 1, 0);
            elsewhere.setTripId(UUID.randomUUID());
            when(activityService.getActivity(tripId, elsewhere.getId(), userId))
                    .thenThrow(new ResourceNotFoundException("Activity", elsewhere.getId().toString()));
            mockMvc.perform(htmx(post(base() + "/activities/" + elsewhere.getId() + "/delete")).with(csrf()))
                    .andExpect(status().isNotFound());
            verify(activityService, never()).deleteActivity(elsewhere.getId(), userId);
        }

        @Test
        @DisplayName("without a CSRF token - 403, nothing is deleted")
        void delete_noCsrf() throws Exception {
            ActivityResponse temple = stop("淺草寺", 2, 0);
            tripWithStops(temple);

            mockMvc.perform(htmx(post(base() + "/activities/" + temple.getId() + "/delete")))
                    .andExpect(status().isForbidden());
            verify(activityService, never()).deleteActivity(any(), any());
        }
    }

    @Nested
    @DisplayName("POST /activities/reorder")
    class ReorderTests {

        @Test
        @DisplayName("with htmx - saves the order and answers with the day alone")
        void reorder_htmx() throws Exception {
            ActivityResponse temple = stop("淺草寺", 2, 1);
            ActivityResponse tower = stop("晴空塔", 2, 0);
            tripWithStops(tower, temple);

            String fragment = body(mockMvc.perform(htmx(post(base() + "/activities/reorder"))
                            .param("day", "2").param("ids", tower.getId() + "," + temple.getId()).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: day")));

            assertThat(fragment).contains("id=\"route-day\"", "data-day=\"2\"").doesNotContain("hx-swap-oob", "<html");
            ArgumentCaptor<ReorderActivitiesRequest> request = ArgumentCaptor.forClass(ReorderActivitiesRequest.class);
            verify(activityService).reorderActivities(eq(tripId), request.capture(), eq(userId));
            assertThat(request.getValue().getDay()).isEqualTo(2);
            assertThat(request.getValue().getActivityIds()).containsExactly(tower.getId(), temple.getId());
        }

        @Test
        @DisplayName("without htmx - saves and redirects to the day")
        void reorder_form() throws Exception {
            tripWithStops();

            mockMvc.perform(post(base() + "/activities/reorder").with(oidcLogin())
                            .param("day", "2").param("ids", UUID.randomUUID().toString()).with(csrf()))
                    .andExpect(redirectedUrl(base() + "/activities?day=2"));
        }

        @Test
        @DisplayName("the day changed meanwhile - 400; no right to edit - 403; ids that are not ids - 400")
        void reorder_refused() throws Exception {
            tripWithStops();
            when(activityService.reorderActivities(eq(tripId), any(), eq(userId)))
                    .thenThrow(new BusinessException("REORDER_MISMATCH", "count mismatch"));
            mockMvc.perform(htmx(post(base() + "/activities/reorder"))
                    .param("day", "1").param("ids", UUID.randomUUID().toString()).with(csrf()))
                    .andExpect(status().isBadRequest());

            when(activityService.reorderActivities(eq(tripId), any(), eq(userId)))
                    .thenThrow(new ForbiddenException("activity", "reorder"));
            mockMvc.perform(htmx(post(base() + "/activities/reorder"))
                    .param("day", "1").param("ids", UUID.randomUUID().toString()).with(csrf()))
                    .andExpect(status().isForbidden());

            mockMvc.perform(htmx(post(base() + "/activities/reorder"))
                    .param("day", "1").param("ids", "not-an-id").with(csrf()))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("without a CSRF token - 403, nothing is saved")
        void reorder_noCsrf() throws Exception {
            tripWithStops();

            mockMvc.perform(htmx(post(base() + "/activities/reorder"))
                    .param("day", "1").param("ids", UUID.randomUUID().toString()))
                    .andExpect(status().isForbidden());
            verify(activityService, never()).reorderActivities(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("/activities/optimize")
    class ShorterTests {

        private ActivityResponse temple;
        private ActivityResponse tower;
        private ActivityResponse park;

        @BeforeEach
        void stops() {
            temple = stop("淺草寺", 1, 0);
            tower = stop("晴空塔", 1, 1);
            park = stop("上野公園", 1, 2);
        }

        private RouteOptimizationResponse result(boolean applied, List<UUID> order, double saved) {
            return RouteOptimizationResponse.builder()
                    .tripId(tripId).day(1)
                    .originalOrder(List.of(temple.getId(), tower.getId(), park.getId()))
                    .optimizedOrder(order)
                    .originalDistanceMeters(12400).optimizedDistanceMeters(12400 - saved)
                    .distanceSavedMeters(saved).savingsPercentage(saved / 124)
                    .optimizationApplied(applied).activityCount(3)
                    .build();
        }

        @Test
        @DisplayName("GET with htmx - the new order, how much shorter it is, and a form that applies it")
        void preview_htmx() throws Exception {
            tripWithStops(temple, tower, park);
            when(activityService.getOptimizedRoute(tripId, 1, userId))
                    .thenReturn(result(true, List.of(temple.getId(), park.getId(), tower.getId()), 3300));

            String fragment = body(mockMvc.perform(htmx(get(base() + "/activities/optimize")).param("day", "1"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: shorter")));

            assertThat(fragment)
                    .contains("data-sheet-title=\"最短的順序\"", "data-shorter=\"true\"")
                    .contains("少走 3.3 km（27%）", "12.4 km", "9.1 km", "直線距離")
                    .contains("hx-post=\"" + base() + "/activities/optimize\"", "name=\"day\" value=\"1\"")
                    .contains("name=\"ids\" value=\"" + temple.getId() + "," + park.getId() + "," + tower.getId() + "\"")
                    .contains("href=\"" + base() + "/activities?day=1\"", ">換成這個順序<")
                    .doesNotContain("<html");
            assertThat(fragment.indexOf("上野公園")).isLessThan(fragment.indexOf("晴空塔"));
            verify(activityService, never()).applyOptimizedRoute(any(), anyInt(), any(), any());
        }

        @Test
        @DisplayName("GET when the order is already the shortest - says so, with nothing to apply")
        void preview_nothingToGain() throws Exception {
            tripWithStops(temple, tower, park);
            when(activityService.getOptimizedRoute(tripId, 1, userId))
                    .thenReturn(result(false, List.of(temple.getId(), tower.getId(), park.getId()), 0));

            String fragment = body(mockMvc.perform(htmx(get(base() + "/activities/optimize")).param("day", "1"))
                    .andExpect(status().isOk()));

            assertThat(fragment).contains("data-shorter=\"false\"", "現在的順序已經是最短的了。", ">知道了<")
                    .doesNotContain("hx-post", "shorter-apply");
        }

        @Test
        @DisplayName("GET opened directly - the route page of the day with the preview in the open sheet")
        void preview_direct() throws Exception {
            tripWithStops(temple, tower, park);
            when(activityService.getOptimizedRoute(tripId, 1, userId))
                    .thenReturn(result(true, List.of(temple.getId(), park.getId(), tower.getId()), 3300));

            String page = body(mockMvc.perform(get(base() + "/activities/optimize").param("day", "1").with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/list")));

            assertThat(page).contains("open=\"open\"", ">最短的順序</h2>", "data-testid=\"shorter\"",
                    "data-close-href=\"" + base() + "/activities?day=1\"");
        }

        @Test
        @DisplayName("GET as a viewer - sent back to the list and told why")
        void preview_viewer() throws Exception {
            asViewer();
            tripWithStops(temple, tower, park);

            mockMvc.perform(htmx(get(base() + "/activities/optimize")).param("day", "1")).andExpect(sentBack(base() + "/activities", BaseWebController.VIEW_ONLY));
            verify(activityService, never()).getOptimizedRoute(any(), anyInt(), any());
        }

        @Test
        @DisplayName("POST with htmx - applies the order, answers with the day, closes the sheet")
        void apply_htmx() throws Exception {
            tripWithStops(temple, park, tower);
            List<UUID> order = List.of(temple.getId(), park.getId(), tower.getId());

            ResultActions result = mockMvc.perform(htmx(post(base() + "/activities/optimize"))
                            .param("day", "1")
                            .param("ids", temple.getId() + "," + park.getId() + "," + tower.getId()).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: day-update"))
                    .andExpect(header().string("HX-Retarget", "#route-day"));

            assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已換成比較短的順序");
            verify(activityService).applyOptimizedRoute(tripId, 1, order, userId);
        }

        @Test
        @DisplayName("POST refused: the day changed since the preview - 400; no right to edit - 403")
        void apply_refused() throws Exception {
            tripWithStops(temple, tower, park);
            when(activityService.applyOptimizedRoute(eq(tripId), eq(1), any(), eq(userId)))
                    .thenThrow(new BusinessException("OPTIMIZATION_MISMATCH", "count mismatch"));
            mockMvc.perform(htmx(post(base() + "/activities/optimize"))
                    .param("day", "1").param("ids", temple.getId().toString()).with(csrf()))
                    .andExpect(status().isBadRequest());

            when(activityService.applyOptimizedRoute(eq(tripId), eq(1), any(), eq(userId)))
                    .thenThrow(new ForbiddenException("activity", "reorder"));
            mockMvc.perform(htmx(post(base() + "/activities/optimize"))
                    .param("day", "1").param("ids", temple.getId().toString()).with(csrf()))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("POST /recalculate-transport")
    class RecalculateTests {

        @Test
        @DisplayName("with htmx - recalculates the trip, answers with the day the page was showing and what is still estimated")
        void recalculate_htmx() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0), stop("明治神宮", 2, 0), stop("澀谷", 2, 1));
            when(activityService.recalculateAllTransport(tripId, userId, 50)).thenReturn(RecalculationResult.builder()
                    .totalActivities(3).apiSuccessCount(1).fallbackCount(2).rateLimitReached(true).build());

            ResultActions result = mockMvc.perform(htmx(post(base() + "/recalculate-transport")).param("day", "2").with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: day-update"))
                    .andExpect(header().string("HX-Retarget", "#route-day"));

            assertThat(sheetDoneMessage(result.andReturn()))
                    .isEqualTo("交通時間已重新計算。有 2 段查不到路線，用直線距離估算。這次能查的路線數到上限了，其餘的維持原本的時間。");
            assertThat(body(result)).contains("data-day=\"2\"", "明治神宮");
        }

        @Test
        @DisplayName("without htmx - recalculates and redirects to the day with the message")
        void recalculate_form() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0), stop("明治神宮", 1, 1));
            when(activityService.recalculateAllTransport(tripId, userId, 50)).thenReturn(RecalculationResult.builder()
                    .totalActivities(2).apiSuccessCount(1).build());

            mockMvc.perform(post(base() + "/recalculate-transport").with(oidcLogin()).param("day", "1").with(csrf()))
                    .andExpect(redirectedUrl(base() + "/activities?day=1"))
                    .andExpect(flash().attribute("success", "交通時間已重新計算。"));
        }

        @Test
        @DisplayName("no right to edit - 403; without a CSRF token - 403")
        void recalculate_refused() throws Exception {
            tripWithStops();
            when(activityService.recalculateAllTransport(tripId, userId, 50))
                    .thenThrow(new ForbiddenException("activity", "recalculate transport"));
            mockMvc.perform(htmx(post(base() + "/recalculate-transport")).with(csrf())).andExpect(status().isForbidden());

            mockMvc.perform(htmx(post(base() + "/recalculate-transport"))).andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("GET /activities/weather")
    class WeatherTests {

        private LocalDate today;

        @BeforeEach
        void nearTrip() {
            today = LocalDate.now(TAIPEI);
            testTrip.setStartDate(today);
            testTrip.setEndDate(today.plusDays(2));
        }

        @Test
        @DisplayName("with htmx - the day's forecast at its first stop with a position, in the page's words")
        void weather_htmx() throws Exception {
            ActivityResponse typed = stop("巷口的麵店", 2, 0);
            typed.setPlace(place("巷口的麵店", 0, 0, null));
            ActivityResponse temple = stop("淺草寺", 2, 1);
            temple.setPlace(place("淺草寺", 35.7148, 139.7967, null));
            tripWithStops(typed, temple);
            WeatherForecast forecast = WeatherForecast.builder().date(today.plusDays(1)).condition("Rain")
                    .tempHigh(23.6).tempLow(16.4).rainProbability(0.62).build();
            when(weatherService.getWeatherForDate(35.7148, 139.7967, today.plusDays(1)))
                    .thenReturn(WeatherResponse.forDate(35.7148, 139.7967, today.plusDays(1), forecast));

            String fragment = body(mockMvc.perform(htmx(get(base() + "/activities/weather")).param("day", "2"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("activity/fragments :: weather")));

            assertThat(fragment)
                    .contains("id=\"route-weather\"", "data-state=\"ready\"", "雨", "24°", "16°", "淺草寺一帶的預報", "降雨機率 62%")
                    .doesNotContain("<html", "hx-get");
            verify(rateLimitService).isAllowed("weather:user:" + userId, 30);
        }

        @Test
        @DisplayName("no forecast (none available, the service failed, too many requests, no position) - says so")
        void weather_none() throws Exception {
            ActivityResponse temple = stop("淺草寺", 1, 0);
            tripWithStops(temple);
            double lat = temple.getPlace().getLatitude();
            double lng = temple.getPlace().getLongitude();

            when(weatherService.getWeatherForDate(lat, lng, today)).thenReturn(WeatherResponse.notAvailable(lat, lng, today));
            assertThat(body(mockMvc.perform(htmx(get(base() + "/activities/weather")).param("day", "1")).andExpect(status().isOk())))
                    .contains("data-state=\"none\"", "現在拿不到這一天的天氣預報。");

            when(weatherService.getWeatherForDate(lat, lng, today)).thenThrow(new IllegalStateException("down"));
            assertThat(body(mockMvc.perform(htmx(get(base() + "/activities/weather")).param("day", "1")).andExpect(status().isOk())))
                    .contains("data-state=\"none\"");

            when(rateLimitService.isAllowed(anyString(), anyInt())).thenReturn(false);
            assertThat(body(mockMvc.perform(htmx(get(base() + "/activities/weather")).param("day", "1")).andExpect(status().isOk())))
                    .contains("data-state=\"none\"");

            // day 2 has no stop: nothing to ask the service
            assertThat(body(mockMvc.perform(htmx(get(base() + "/activities/weather")).param("day", "2")).andExpect(status().isOk())))
                    .contains("data-state=\"none\"");
            verify(weatherService, never()).getWeatherForDate(anyDouble(), anyDouble(), eq(today.plusDays(1)));
        }

        @Test
        @DisplayName("without htmx - redirected to the day; a trip that cannot be opened - back to the trip list")
        void weather_direct() throws Exception {
            tripWithStops(stop("淺草寺", 1, 0));
            mockMvc.perform(get(base() + "/activities/weather").param("day", "2").with(oidcLogin()))
                    .andExpect(redirectedUrl(base() + "/activities?day=2"));

            when(tripService.getTrip(tripId, userId)).thenReturn(null);
            mockMvc.perform(htmx(get(base() + "/activities/weather"))).andExpect(header().string("HX-Redirect", "/trips"));
        }
    }
}
