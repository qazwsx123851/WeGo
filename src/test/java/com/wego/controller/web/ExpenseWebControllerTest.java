package com.wego.controller.web;

import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.SettlementResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.SplitType;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.security.UserPrincipal;
import com.wego.service.ActivityService;
import com.wego.service.ExpenseService;
import com.wego.service.ExpenseViewHelper;
import com.wego.service.PersonalExpenseService;
import com.wego.service.SettlementService;
import com.wego.service.TripService;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static com.wego.controller.web.LayoutAssertions.SAMPLE_ERROR;
import static com.wego.controller.web.LayoutAssertions.SAMPLE_SUCCESS;
import static com.wego.controller.web.LayoutAssertions.showsServerMessages;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests for ExpenseWebController.
 *
 * @contract
 *   - Tests list, create form, create submission, detail, edit form, update, statistics endpoints
 *   - Verifies model attributes and view names
 *   - Tests authentication and permission checks
 */
@WebMvcTest(ExpenseWebController.class)
@ActiveProfiles("test")
class ExpenseWebControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;

    @MockBean
    private TripService tripService;

    @MockBean
    private ExpenseService expenseService;

    @MockBean
    private ActivityService activityService;

    @MockBean
    private ExpenseViewHelper expenseViewHelper;

    @MockBean
    private SettlementService settlementService;

    @MockBean
    private PersonalExpenseService personalExpenseService;

    private UUID userId;
    private UUID tripId;
    private UUID expenseId;
    private User testUser;
    private UserPrincipal testPrincipal;
    private TripResponse testTrip;
    private ExpenseResponse testExpense;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        tripId = UUID.randomUUID();
        expenseId = UUID.randomUUID();

        testUser = User.builder()
                .id(userId)
                .email("test@example.com")
                .nickname("Test User")
                .avatarUrl("https://example.com/avatar.jpg")
                .provider("google")
                .providerId("google-id")
                .build();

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

        testExpense = ExpenseResponse.builder()
                .id(expenseId)
                .tripId(tripId)
                .description("Lunch")
                .amount(new BigDecimal("500.00"))
                .currency("TWD")
                .paidBy(userId)
                .paidByName("Test User")
                .splitType(SplitType.EQUAL)
                .category("food")
                .expenseDate(LocalDate.now())
                .build();

        testPrincipal = new UserPrincipal(testUser);

        // Default stubs for ExpenseViewHelper
        when(expenseViewHelper.groupExpensesByDate(any())).thenReturn(new TreeMap<>());
        when(expenseViewHelper.calculatePerPersonAverage(any(), any(int.class))).thenReturn(BigDecimal.ZERO);
        when(expenseViewHelper.parseSplitType(any())).thenReturn(SplitType.EQUAL);
        when(expenseViewHelper.buildSplits(any(), any(), any(), any(), any(), any())).thenReturn(List.of());
    }

    private RequestPostProcessor oauth2Login() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    @Nested
    @DisplayName("GET /trips/{tripId}/expenses")
    class ListExpensesTests {

        @Test
        @DisplayName("should return expense list view with model attributes")
        void listExpenses_authenticated_shouldReturnListView() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.getExpensesByTrip(tripId, userId)).thenReturn(List.of(testExpense));
            when(settlementService.calculateSettlement(tripId, userId))
                    .thenReturn(SettlementResponse.builder()
                            .totalExpenses(new BigDecimal("500.00"))
                            .baseCurrency("TWD")
                            .expenseCount(1)
                            .userBalances(Map.of(userId, new BigDecimal("250.00")))
                            .build());

            mockMvc.perform(get("/trips/{tripId}/expenses", tripId).with(oauth2Login()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(model().attributeExists(
                            "trip", "expenses", "expensesByDate",
                            "totalExpense", "perPersonAverage", "userBalance",
                            "defaultCurrency", "conversionWarnings", "name", "picture"));
        }

        @Test
        @DisplayName("shows the server's success and error messages (listExpenses)")
        void listExpenses_authenticated_shouldReturnListView_showsServerMessages() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.getExpensesByTrip(tripId, userId)).thenReturn(List.of(testExpense));
            when(settlementService.calculateSettlement(tripId, userId))
                    .thenReturn(SettlementResponse.builder()
                            .totalExpenses(new BigDecimal("500.00"))
                            .baseCurrency("TWD")
                            .expenseCount(1)
                            .userBalances(Map.of(userId, new BigDecimal("250.00")))
                            .build());

            mockMvc.perform(get("/trips/{tripId}/expenses", tripId).with(oauth2Login())
                            .flashAttr("success", SAMPLE_SUCCESS)
                            .flashAttr("error", SAMPLE_ERROR))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/list"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(showsServerMessages())
                    .andExpect(model().attributeExists(
                            "trip", "expenses", "expensesByDate",
                            "totalExpense", "perPersonAverage", "userBalance",
                            "defaultCurrency", "conversionWarnings", "name", "picture"));
        }

        @Test
        @DisplayName("should redirect to the trip list when trip not found")
        void listExpenses_tripNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get("/trips/{tripId}/expenses", tripId).with(oauth2Login()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }
    }

    @Nested
    @DisplayName("GET /trips/{tripId}/expenses/create")
    class ShowCreateFormTests {

        @Test
        @DisplayName("should return create form view for owner")
        void showCreateForm_owner_shouldReturnView() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            mockMvc.perform(get("/trips/{tripId}/expenses/create", tripId).with(oauth2Login()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/create"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(model().attributeExists(
                            "trip", "tripId", "members", "currentUserId",
                            "name", "picture"));
        }

        @Test
        @DisplayName("shows the server's success and error messages (showCreateForm)")
        void showCreateForm_owner_shouldReturnView_showsServerMessages() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            mockMvc.perform(get("/trips/{tripId}/expenses/create", tripId).with(oauth2Login())
                            .flashAttr("success", SAMPLE_SUCCESS)
                            .flashAttr("error", SAMPLE_ERROR))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/create"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(showsServerMessages())
                    .andExpect(model().attributeExists(
                            "trip", "tripId", "members", "currentUserId",
                            "name", "picture"));
        }

        @Test
        @DisplayName("should redirect when viewer tries to access create form")
        void showCreateForm_viewer_shouldRedirect() throws Exception {
            TripResponse.MemberSummary viewerMember = TripResponse.MemberSummary.builder()
                    .userId(userId)
                    .nickname("Test User")
                    .role(Role.VIEWER)
                    .build();

            TripResponse viewerTrip = TripResponse.builder()
                    .id(tripId)
                    .title("Tokyo Trip")
                    .baseCurrency("TWD")
                    .members(List.of(viewerMember))
                    .build();

            when(tripService.getTrip(tripId, userId)).thenReturn(viewerTrip);

            mockMvc.perform(get("/trips/{tripId}/expenses/create", tripId).with(oauth2Login()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses?error=access_denied"));
        }
    }

    @Nested
    @DisplayName("POST /trips/{tripId}/expenses")
    class CreateExpenseTests {

        @Test
        @DisplayName("should create expense and redirect to list")
        void createExpense_validData_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.createExpense(eq(tripId), any(), eq(userId)))
                    .thenReturn(testExpense);

            mockMvc.perform(post("/trips/{tripId}/expenses", tripId)
                            .param("amount", "500.00")
                            .param("currency", "TWD")
                            .param("description", "Lunch")
                            .param("category", "food")
                            .param("expenseDate", LocalDate.now().toString())
                            .param("payerId", userId.toString())
                            .param("splitMethod", "EQUAL")
                            .with(oauth2Login())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses"));
        }

        @Test
        @DisplayName("should redirect to the trip list when trip not found on create")
        void createExpense_tripNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId))
                    .thenThrow(new ResourceNotFoundException("Trip", tripId.toString()));

            mockMvc.perform(post("/trips/{tripId}/expenses", tripId)
                            .param("amount", "500.00")
                            .param("description", "Lunch")
                            .param("payerId", userId.toString())
                            .with(oauth2Login())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"));
        }
    }

    @Nested
    @DisplayName("GET /trips/{tripId}/expenses/{expenseId}")
    class ShowExpenseDetailTests {

        @Test
        @DisplayName("should return expense detail view with model attributes")
        void showDetail_shouldReturnView() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.getExpense(expenseId, userId)).thenReturn(testExpense);

            mockMvc.perform(get("/trips/{tripId}/expenses/{expenseId}", tripId, expenseId)
                            .with(oauth2Login()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/detail"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(model().attributeExists(
                            "trip", "expense", "canEdit", "isOwner",
                            "name", "picture"))
                    .andExpect(model().attribute("canEdit", true))
                    .andExpect(model().attribute("isOwner", true));
        }

        @Test
        @DisplayName("should redirect when expense not found")
        void showDetail_expenseNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.getExpense(expenseId, userId))
                    .thenThrow(new ResourceNotFoundException("Expense", expenseId.toString()));

            mockMvc.perform(get("/trips/{tripId}/expenses/{expenseId}", tripId, expenseId)
                            .with(oauth2Login()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses?error=expense_not_found"));
        }
    }

    @Nested
    @DisplayName("GET /trips/{tripId}/expenses/{expenseId}/edit")
    class ShowEditFormTests {

        @Test
        @DisplayName("should return edit form for owner")
        void showEditForm_owner_shouldReturnView() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.getExpense(expenseId, userId)).thenReturn(testExpense);

            mockMvc.perform(get("/trips/{tripId}/expenses/{expenseId}/edit", tripId, expenseId)
                            .with(oauth2Login()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/create"))
                    .andExpect(model().attributeExists(
                            "trip", "tripId", "members", "currentUserId",
                            "expense", "name", "picture"));
        }

        @Test
        @DisplayName("shows the server's success and error messages (showEditForm)")
        void showEditForm_owner_shouldReturnView_showsServerMessages() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.getExpense(expenseId, userId)).thenReturn(testExpense);

            mockMvc.perform(get("/trips/{tripId}/expenses/{expenseId}/edit", tripId, expenseId)
                            .with(oauth2Login())
                            .flashAttr("success", SAMPLE_SUCCESS)
                            .flashAttr("error", SAMPLE_ERROR))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/create"))
                    .andExpect(showsServerMessages())
                    .andExpect(model().attributeExists(
                            "trip", "tripId", "members", "currentUserId",
                            "expense", "name", "picture"));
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
                    .baseCurrency("TWD")
                    .members(List.of(viewerMember))
                    .build();

            when(tripService.getTrip(tripId, userId)).thenReturn(viewerTrip);

            mockMvc.perform(get("/trips/{tripId}/expenses/{expenseId}/edit", tripId, expenseId)
                            .with(oauth2Login()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses?error=access_denied"));
        }
    }

    @Nested
    @DisplayName("POST /trips/{tripId}/expenses/{expenseId}")
    class UpdateExpenseTests {

        @Test
        @DisplayName("should update expense and redirect to list")
        void updateExpense_validData_shouldRedirect() throws Exception {
            when(expenseService.updateExpense(eq(expenseId), any(), eq(userId)))
                    .thenReturn(testExpense);

            mockMvc.perform(post("/trips/{tripId}/expenses/{expenseId}", tripId, expenseId)
                            .param("amount", "600.00")
                            .param("currency", "TWD")
                            .param("description", "Dinner")
                            .param("category", "food")
                            .param("expenseDate", LocalDate.now().toString())
                            .param("payerId", userId.toString())
                            .param("splitMethod", "EQUAL")
                            .with(oauth2Login())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses"));
        }

        @Test
        @DisplayName("should redirect when update throws ResourceNotFoundException")
        void updateExpense_notFound_shouldRedirect() throws Exception {
            when(expenseService.updateExpense(eq(expenseId), any(), eq(userId)))
                    .thenThrow(new ResourceNotFoundException("Expense", expenseId.toString()));

            mockMvc.perform(post("/trips/{tripId}/expenses/{expenseId}", tripId, expenseId)
                            .param("amount", "600.00")
                            .param("description", "Dinner")
                            .param("payerId", userId.toString())
                            .with(oauth2Login())
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses"));
        }
    }

    @Nested
    @DisplayName("GET /trips/{tripId}/expenses/statistics")
    class ShowStatisticsTests {

        @Test
        @DisplayName("should return statistics view with model attributes")
        void showStatistics_shouldReturnView() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

            mockMvc.perform(get("/trips/{tripId}/expenses/statistics", tripId)
                            .with(oauth2Login()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("expense/statistics"))
                    .andExpect(usesPageLayout(NAV_TRIP, "expenses"))
                    .andExpect(model().attributeExists("trip", "tripId", "name", "picture"));
        }

        @Test
        @DisplayName("should redirect when trip not found")
        void showStatistics_tripNotFound_shouldRedirect() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(null);

            mockMvc.perform(get("/trips/{tripId}/expenses/statistics", tripId)
                            .with(oauth2Login()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
        }
    }

    /**
     * Every message this controller hands to the next page (UI refactor 1.7): where the
     * redirect goes and that the message travels as a flash attribute for the layout to show.
     */
    @Nested
    @DisplayName("Messages shown after a redirect")
    class ServerMessageTests {

        private static final String INTERNAL = "internal detail that must not reach the page";

        private MockHttpServletRequestBuilder createRequest() {
            return post("/trips/{tripId}/expenses", tripId)
                    .param("amount", "500.00")
                    .param("currency", "TWD")
                    .param("description", "Lunch")
                    .param("category", "food")
                    .param("expenseDate", LocalDate.now().toString())
                    .param("payerId", userId.toString())
                    .param("splitMethod", "EQUAL")
                    .with(oauth2Login())
                    .with(csrf());
        }

        private MockHttpServletRequestBuilder updateRequest() {
            return post("/trips/{tripId}/expenses/{expenseId}", tripId, expenseId)
                    .param("amount", "600.00")
                    .param("currency", "TWD")
                    .param("description", "Dinner")
                    .param("category", "food")
                    .param("expenseDate", LocalDate.now().toString())
                    .param("payerId", userId.toString())
                    .param("splitMethod", "EQUAL")
                    .with(oauth2Login())
                    .with(csrf());
        }

        private TripResponse tripWhereUserIsViewer() {
            TripResponse.MemberSummary viewer = TripResponse.MemberSummary.builder()
                    .userId(userId)
                    .nickname("Test User")
                    .role(Role.VIEWER)
                    .build();
            return TripResponse.builder()
                    .id(tripId)
                    .title("Tokyo Trip")
                    .baseCurrency("TWD")
                    .members(List.of(viewer))
                    .build();
        }

        private ResultMatcher errorMessageWithoutInternals() {
            return flash().attribute("error", allOf(
                    instanceOf(String.class),
                    not(containsString(INTERNAL)),
                    not(containsString("not found with id")),
                    not(containsString("You do not have permission"))));
        }

        @Test
        @DisplayName("create: success goes to the list with a success message")
        void create_success_shouldFlashSuccess() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.createExpense(eq(tripId), any(), eq(userId))).thenReturn(testExpense);

            mockMvc.perform(createRequest())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses"))
                    .andExpect(flash().attribute("success", "支出新增成功"));
        }

        @Test
        @DisplayName("create: a viewer goes to the list with an error message")
        void create_viewer_shouldFlashError() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(tripWhereUserIsViewer());

            mockMvc.perform(createRequest())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses"))
                    .andExpect(errorMessageWithoutInternals());
        }

        @Test
        @DisplayName("create: no permission in the service goes to the list with an error message")
        void create_forbidden_shouldFlashError() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.createExpense(eq(tripId), any(), eq(userId)))
                    .thenThrow(new ForbiddenException("expense", "create"));

            mockMvc.perform(createRequest())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses"))
                    .andExpect(errorMessageWithoutInternals());
        }

        @Test
        @DisplayName("create: a missing trip goes to the trip list with an error message")
        void create_tripNotFound_shouldFlashErrorOnDashboard() throws Exception {
            when(tripService.getTrip(tripId, userId))
                    .thenThrow(new ResourceNotFoundException("Trip", tripId.toString()));

            mockMvc.perform(createRequest())
                    .andExpect(redirectedUrl("/trips"))
                    .andExpect(errorMessageWithoutInternals());
        }

        @Test
        @DisplayName("create: an unexpected failure returns to the form with an error message")
        void create_unexpected_shouldFlashErrorOnForm() throws Exception {
            when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
            when(expenseService.createExpense(eq(tripId), any(), eq(userId)))
                    .thenThrow(new RuntimeException(INTERNAL));

            mockMvc.perform(createRequest())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses/create"))
                    .andExpect(errorMessageWithoutInternals());
        }

        @Test
        @DisplayName("update: success goes to the list with a success message")
        void update_success_shouldFlashSuccess() throws Exception {
            when(expenseService.updateExpense(eq(expenseId), any(), eq(userId))).thenReturn(testExpense);

            mockMvc.perform(updateRequest())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses"))
                    .andExpect(flash().attribute("success", "支出更新成功"));
        }

        @Test
        @DisplayName("update: no permission goes to the list with an error message")
        void update_forbidden_shouldFlashError() throws Exception {
            when(expenseService.updateExpense(eq(expenseId), any(), eq(userId)))
                    .thenThrow(new ForbiddenException("expense", "update"));

            mockMvc.perform(updateRequest())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses"))
                    .andExpect(errorMessageWithoutInternals());
        }

        @Test
        @DisplayName("update: a missing expense goes to the list with an error message")
        void update_notFound_shouldFlashError() throws Exception {
            when(expenseService.updateExpense(eq(expenseId), any(), eq(userId)))
                    .thenThrow(new ResourceNotFoundException("Expense", expenseId.toString()));

            mockMvc.perform(updateRequest())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses"))
                    .andExpect(errorMessageWithoutInternals());
        }

        @Test
        @DisplayName("update: an unexpected failure returns to the form with an error message")
        void update_unexpected_shouldFlashErrorOnForm() throws Exception {
            when(expenseService.updateExpense(eq(expenseId), any(), eq(userId)))
                    .thenThrow(new RuntimeException(INTERNAL));

            mockMvc.perform(updateRequest())
                    .andExpect(redirectedUrl("/trips/" + tripId + "/expenses/" + expenseId + "/edit"))
                    .andExpect(errorMessageWithoutInternals());
        }
    }
}
