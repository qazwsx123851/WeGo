package com.wego.controller.web;

import com.wego.dto.request.UpdateTodoRequest;
import com.wego.dto.response.TodoResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import com.wego.entity.TodoStatus;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.security.UserPrincipal;
import com.wego.service.TodoService;
import com.wego.service.TripService;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.wego.controller.web.LayoutAssertions.NAV_TRIP;
import static com.wego.controller.web.LayoutAssertions.usesPageLayout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests for TodoWebController.
 *
 * @contract
 *   - Tests todo list page rendering
 *   - Verifies model attributes and permission flags
 *   - Tests authentication and trip access
 */
@WebMvcTest(TodoWebController.class)
@ActiveProfiles("test")
class TodoWebControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserService userService;

    @MockBean
    private TripService tripService;

    @MockBean
    private TodoService todoService;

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
                .startDate(LocalDate.now().plusDays(10))
                .endDate(LocalDate.now().plusDays(15))
                .baseCurrency("TWD")
                .members(List.of(ownerMember))
                .build();

    }

    private SecurityMockMvcRequestPostProcessors.OAuth2LoginRequestPostProcessor oidcLogin() {
        return SecurityMockMvcRequestPostProcessors.oauth2Login().oauth2User(testPrincipal);
    }

    @Test
    @DisplayName("GET /trips/{id}/todos - should return todo list view with stats")
    void listTodos_authenticated_shouldReturnListView() throws Exception {
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        when(todoService.getTodosByTrip(tripId, userId)).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/trips/{tripId}/todos", tripId).with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "todos"))
                .andExpect(model().attributeExists("trip", "todos", "members",
                        "totalTodos", "completedTodos", "pendingTodos",
                        "inProgressTodos", "canEdit", "name", "picture"))
                .andExpect(model().attribute("canEdit", true))
                .andExpect(model().attribute("totalTodos", 0L))
                .andExpect(model().attribute("completedTodos", 0L));
    }

    @Test
    @DisplayName("GET /trips/{id}/todos - should redirect when trip not found")
    void listTodos_tripNotFound_shouldRedirect() throws Exception {
        when(tripService.getTrip(tripId, userId)).thenReturn(null);

        mockMvc.perform(get("/trips/{tripId}/todos", tripId).with(oidcLogin()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips?error=trip_not_found"));
    }

    @Test
    @DisplayName("GET /trips/{id}/todos - should redirect when not authenticated")
    void listTodos_notAuthenticated_shouldRedirect() throws Exception {
        mockMvc.perform(get("/trips/{tripId}/todos", tripId))
                .andExpect(status().is3xxRedirection());
    }

    // ---- status change from the list page (UI refactor 1.8) ----

    /** The response body with runs of whitespace collapsed, so attribute line breaks do not matter. */
    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString().replaceAll("\\s+", " ");
    }

    private TodoResponse todo(UUID id, String title, TodoStatus status) {
        return TodoResponse.builder()
                .id(id)
                .tripId(tripId)
                .title(title)
                .status(status)
                .build();
    }

    @Test
    @DisplayName("GET /trips/{id}/todos - each row has a toggle form that htmx posts")
    void listTodos_rowsCarryToggleForm() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        when(todoService.getTodosByTrip(tripId, userId))
                .thenReturn(List.of(todo(todoId, "訂機票", TodoStatus.PENDING)));

        String statusUrl = "/trips/" + tripId + "/todos/" + todoId + "/status";
        String page = body(mockMvc.perform(get("/trips/{tripId}/todos", tripId).with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/list")));

        assertThat(page)
                .contains("data-testid=\"todo-row\"", "訂機票")
                // works without JavaScript, and htmx posts to the same address
                .contains("action=\"" + statusUrl + "\"")
                .contains("hx-post=\"" + statusUrl + "\"")
                // the next status in the cycle PENDING -> IN_PROGRESS -> COMPLETED
                .contains("name=\"status\" value=\"IN_PROGRESS\"")
                .contains("id=\"todo-progress\"", "id=\"todo-count-pending\"")
                // counters on the full page are not out-of-band swaps
                .doesNotContain("hx-swap-oob");
    }

    @Test
    @DisplayName("POST .../status with htmx - returns the row and the counters, not a page")
    void changeStatus_htmx_shouldReturnFragment() throws Exception {
        UUID todoId = UUID.randomUUID();
        TodoResponse updated = todo(todoId, "訂機票", TodoStatus.COMPLETED);
        when(todoService.updateTodo(eq(tripId), eq(todoId), any(), eq(userId))).thenReturn(updated);
        when(todoService.getTodosByTrip(tripId, userId))
                .thenReturn(List.of(updated, todo(UUID.randomUUID(), "換日幣", TodoStatus.PENDING)));

        String fragment = body(mockMvc.perform(post("/trips/{tripId}/todos/{todoId}/status", tripId, todoId)
                        .param("status", "COMPLETED")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: status-update")));

        assertThat(fragment)
                .contains("data-testid=\"todo-row\"", "data-status=\"COMPLETED\"")
                .contains("id=\"todo-toggle-" + todoId + "\"")
                // from COMPLETED the toggle goes back to PENDING
                .contains("name=\"status\" value=\"PENDING\"")
                // one of two done
                .contains("id=\"todo-progress\"", ">1/2<")
                .contains("id=\"todo-count-all\"", "id=\"todo-count-pending\"",
                        "id=\"todo-count-in-progress\"", "id=\"todo-count-completed\"")
                // a fragment: no page shell around it
                .doesNotContain("<html", "data-testid=\"app-shell\"");
        // the progress badge and the four tab counts are swapped by id, wherever they are
        assertThat(fragment.split("hx-swap-oob=\"true\"", -1)).hasSize(5 + 1);

        ArgumentCaptor<UpdateTodoRequest> request = ArgumentCaptor.forClass(UpdateTodoRequest.class);
        verify(todoService).updateTodo(eq(tripId), eq(todoId), request.capture(), eq(userId));
        assertThat(request.getValue().getStatus()).isEqualTo(TodoStatus.COMPLETED);
        // only the status is sent; the other fields stay as they are
        assertThat(request.getValue().getTitle()).isNull();
    }

    @Test
    @DisplayName("POST .../status without htmx - redirects to the list")
    void changeStatus_plainForm_shouldRedirectToList() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(todoService.updateTodo(eq(tripId), eq(todoId), any(), eq(userId)))
                .thenReturn(todo(todoId, "訂機票", TodoStatus.IN_PROGRESS));

        mockMvc.perform(post("/trips/{tripId}/todos/{todoId}/status", tripId, todoId)
                        .param("status", "IN_PROGRESS")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/" + tripId + "/todos"));
    }

    @Test
    @DisplayName("POST .../status as a viewer - 403")
    void changeStatus_viewer_shouldReturn403() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(todoService.updateTodo(eq(tripId), eq(todoId), any(), eq(userId)))
                .thenThrow(new ForbiddenException("todo", "update"));

        mockMvc.perform(post("/trips/{tripId}/todos/{todoId}/status", tripId, todoId)
                        .param("status", "COMPLETED")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST .../status for a todo that does not exist - 404")
    void changeStatus_notFound_shouldReturn404() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(todoService.updateTodo(eq(tripId), eq(todoId), any(), eq(userId)))
                .thenThrow(new ResourceNotFoundException("Todo", todoId.toString()));

        mockMvc.perform(post("/trips/{tripId}/todos/{todoId}/status", tripId, todoId)
                        .param("status", "COMPLETED")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST .../status with an unknown status - 400, nothing is changed")
    void changeStatus_unknownStatus_shouldReturn400() throws Exception {
        mockMvc.perform(post("/trips/{tripId}/todos/{todoId}/status", tripId, UUID.randomUUID())
                        .param("status", "DONE")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isBadRequest());

        verify(todoService, never()).updateTodo(any(), any(), any(), any());
    }

    @Test
    @DisplayName("POST .../status without a CSRF token - 403, nothing is changed")
    void changeStatus_withoutCsrf_shouldReturn403() throws Exception {
        mockMvc.perform(post("/trips/{tripId}/todos/{todoId}/status", tripId, UUID.randomUUID())
                        .param("status", "COMPLETED")
                        .header("HX-Request", "true")
                        .with(oidcLogin()))
                .andExpect(status().isForbidden());

        verify(todoService, never()).updateTodo(any(), any(), any(), any());
    }
}
