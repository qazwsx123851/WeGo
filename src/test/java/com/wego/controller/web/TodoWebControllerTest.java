package com.wego.controller.web;

import tools.jackson.databind.ObjectMapper;
import com.wego.dto.request.CreateTodoRequest;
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
import com.wego.service.TodoViewHelper;
import com.wego.service.TripService;
import com.wego.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;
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
import static org.mockito.Mockito.doThrow;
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
 *   - The todo page: what it shows to an editor and to a viewer
 *   - The form's addresses: a fragment for the sheet (htmx) and the whole page with the
 *     sheet open (opened directly)
 *   - Adding, editing, deleting and ticking: the answer to htmx and to a plain form post
 *   - 200 / 403 / 404 for every address
 */
@WebMvcTest(TodoWebController.class)
@Import({TodoViewHelper.class, ViewerTime.class})
@ActiveProfiles("test")
class TodoWebControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private TripService tripService;

    @MockitoBean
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

    private String base() {
        return "/trips/" + tripId + "/todos";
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

    private void tripWithTodos(TodoResponse... todos) {
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        when(todoService.getTodosByTrip(tripId, userId)).thenReturn(List.of(todos));
    }

    /** The message the page shows when the sheet closes, read from the HX-Trigger header. */
    private String sheetDoneMessage(MvcResult result) throws Exception {
        String header = result.getResponse().getHeader("HX-Trigger");
        assertThat(header).as("HX-Trigger").isNotNull().matches("[\\x20-\\x7e]+");
        return new ObjectMapper().readTree(header).path(BaseWebController.SHEET_DONE_EVENT).path("message").asString();
    }

    // ---- the list ----

    @Test
    @DisplayName("GET /todos from an open page asking again (X-WeGo-Refresh) - the list and its counters, not a page")
    void listTodos_refresh_shouldReturnTheBoardAlone() throws Exception {
        tripWithTodos();

        String part = body(mockMvc.perform(get(base()).with(oidcLogin()).header("X-WeGo-Refresh", "1"))
                .andExpect(status().isOk())
                .andExpect(view().name(TodoWebController.BOARD_FRAGMENT)));

        assertThat(part)
                .contains("id=\"todo-list\"", "data-live-area=\"todos members\"", "data-live-href=\"" + base() + "\"")
                // the counters go to their own places
                .contains("hx-swap-oob=\"true\"")
                .doesNotContain("<html", "id=\"route-sheet\"");
    }

    @Test
    @DisplayName("GET /todos asking again for a trip one may not see - the page's own refusal, no fragment")
    void listTodos_refresh_notAMember() throws Exception {
        when(tripService.getTrip(tripId, userId)).thenThrow(new ForbiddenException("trip", "view"));

        mockMvc.perform(get(base()).with(oidcLogin()).header("X-WeGo-Refresh", "1"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("GET /todos when the trip cannot be read (the database is down) - the error page with 500, not \"no such trip\"")
    void listTodos_tripCannotBeRead() throws Exception {
        when(tripService.getTrip(tripId, userId))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("connection refused"));

        mockMvc.perform(get(base()).with(oidcLogin()))
                .andExpect(status().isInternalServerError())
                .andExpect(view().name("error/error"))
                .andExpect(flash().attributeCount(0));
    }

    @Test
    @DisplayName("GET /todos - the todo page, rebuilt: board, tabs, and the sheet closed")
    void listTodos_authenticated_shouldReturnListView() throws Exception {
        tripWithTodos();

        String page = body(mockMvc.perform(get(base()).with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "todos"))
                .andExpect(model().attributeExists("trip", "board", "members", "canEdit", "tripBase"))
                .andExpect(model().attribute("canEdit", true))
                .andExpect(model().attribute("tripBase", "/trips/" + tripId)));

        assertThat(page)
                .contains("data-page=\"todos\"")
                .contains("data-testid=\"empty-state\"", "還沒有待辦")
                .contains("href=\"" + base() + "/new\"")
                // the sheet is on the page, closed
                .contains("id=\"route-sheet\"")
                .doesNotContain("open=\"open\"")
                // a rebuilt page loads neither of the two libraries
                .doesNotContain("animejs", "flatpickr", "/js/todo.js");
    }

    @Test
    @DisplayName("GET /todos - each row has a tick form that htmx posts, and a link to edit it")
    void listTodos_rowsCarryToggleFormAndEditLink() throws Exception {
        UUID todoId = UUID.randomUUID();
        UUID doneId = UUID.randomUUID();
        tripWithTodos(todo(todoId, "訂機票", TodoStatus.PENDING), todo(doneId, "換日幣", TodoStatus.COMPLETED));

        String statusUrl = base() + "/" + todoId + "/status";
        String page = body(mockMvc.perform(get(base()).with(oidcLogin())).andExpect(status().isOk()));

        assertThat(page)
                .contains("data-testid=\"todo-row\"", "訂機票", "data-status=\"PENDING\"", "data-status=\"COMPLETED\"")
                // works without JavaScript, and htmx posts to the same address
                .contains("action=\"" + statusUrl + "\"", "hx-post=\"" + statusUrl + "\"")
                .contains("hx-target=\"#todo-list\"", "hx-swap=\"outerHTML\"")
                // a tick completes; ticking a completed one puts it back
                .contains("name=\"status\" value=\"COMPLETED\"", "name=\"status\" value=\"PENDING\"")
                .contains("id=\"todo-toggle-" + todoId + "\"")
                .contains("href=\"" + base() + "/" + todoId + "/edit\"")
                .contains("id=\"todo-progress\"", ">1/2<", "id=\"todo-count-pending\"")
                // counters on the full page are not out-of-band swaps
                .doesNotContain("hx-swap-oob");
    }

    @Test
    @DisplayName("GET /todos as a viewer - the todos, and nothing that changes them")
    void listTodos_viewer_shouldOfferNoChanges() throws Exception {
        asViewer();
        tripWithTodos(todo(UUID.randomUUID(), "訂機票", TodoStatus.PENDING));

        String page = body(mockMvc.perform(get(base()).with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(model().attribute("canEdit", false)));

        assertThat(page)
                .contains("訂機票", "還沒完成")
                .doesNotContain("todo-toggle", "todo-edit", "todo-add", "/todos/new", "hx-post");
    }

    @Test
    @DisplayName("GET /todos - a todo due before today is overdue; a completed one is not")
    void listTodos_overdue_shouldBeMarked() throws Exception {
        TodoResponse late = todo(UUID.randomUUID(), "買保險", TodoStatus.PENDING);
        late.setDueDate(LocalDate.of(2020, 4, 2));
        TodoResponse done = todo(UUID.randomUUID(), "訂機票", TodoStatus.COMPLETED);
        done.setDueDate(LocalDate.of(2020, 4, 8));
        tripWithTodos(late, done);

        String page = body(mockMvc.perform(get(base()).with(oidcLogin())).andExpect(status().isOk()));

        assertThat(page).contains("過期 04/02").contains(">04/08<").doesNotContain("過期 04/08");
    }

    @Test
    @DisplayName("GET /todos - should redirect when trip not found")
    void listTodos_tripNotFound_shouldRedirect() throws Exception {
        when(tripService.getTrip(tripId, userId)).thenReturn(null);

        mockMvc.perform(get(base()).with(oidcLogin()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips"))
                .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
    }

    @Test
    @DisplayName("GET /todos - should redirect when not authenticated")
    void listTodos_notAuthenticated_shouldRedirect() throws Exception {
        mockMvc.perform(get(base()))
                .andExpect(status().is3xxRedirection());
    }

    // ---- the form: new ----

    @Test
    @DisplayName("GET /todos/new with htmx - the form alone, for the sheet")
    void newTodo_htmx_shouldReturnFormFragment() throws Exception {
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

        String fragment = body(mockMvc.perform(get(base() + "/new").header("HX-Request", "true").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: editor")));

        assertThat(fragment)
                .contains("data-sheet-title=\"新增待辦\"")
                .contains("action=\"" + base() + "\"", "hx-post=\"" + base() + "\"", "hx-target=\"#route-sheet-body\"")
                .contains("name=\"title\"", "name=\"assigneeId\"", "name=\"dueDate\"", "name=\"description\"")
                .contains("type=\"date\"", "Test User", "name=\"_csrf\"")
                // a new todo has no progress to choose and nothing to delete
                .doesNotContain("name=\"status\"", "todo-delete")
                .doesNotContain("<html", "data-testid=\"app-shell\"");
        verify(todoService, never()).getTodosByTrip(any(), any());
    }

    @Test
    @DisplayName("GET /todos/new opened directly - the todo page with the form in the open sheet")
    void newTodo_direct_shouldReturnPageWithOpenSheet() throws Exception {
        tripWithTodos(todo(UUID.randomUUID(), "訂機票", TodoStatus.PENDING));

        String page = body(mockMvc.perform(get(base() + "/new").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "todos")));

        assertThat(page)
                // the list is underneath
                .contains("data-testid=\"todo-row\"", "訂機票")
                // the sheet is open and knows where closing leads, also without JavaScript
                .contains("open=\"open\"", "data-close-href=\"" + base() + "\"")
                .contains("data-testid=\"route-sheet-close\" href=\"" + base() + "\"")
                .contains(">新增待辦</h2>", "id=\"todo-form\"", "data-testid=\"todo-cancel\"");
    }

    @Test
    @DisplayName("GET /todos/new as a viewer - 403")
    void newTodo_viewer_shouldReturn403() throws Exception {
        asViewer();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

        mockMvc.perform(get(base() + "/new").header("HX-Request", "true").with(oidcLogin()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /todos/new for a trip that cannot be opened - back to the trip list")
    void newTodo_tripNotFound_shouldRedirect() throws Exception {
        when(tripService.getTrip(tripId, userId)).thenReturn(null);

        mockMvc.perform(get(base() + "/new").with(oidcLogin()))
                .andExpect(redirectedUrl("/trips"))
                .andExpect(flash().attribute("error", BaseWebController.TRIP_NOT_FOUND));
    }

    // ---- adding ----

    @Test
    @DisplayName("POST /todos with htmx - saves, answers with the list, and closes the sheet")
    void createTodo_htmx_shouldReturnBoardAndCloseSheet() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(todoService.createTodo(eq(tripId), any(), eq(userId))).thenReturn(todo(todoId, "訂機票", TodoStatus.PENDING));
        tripWithTodos(todo(todoId, "訂機票", TodoStatus.PENDING));

        ResultActions result = mockMvc.perform(post(base())
                        .param("title", "  訂機票  ")
                        .param("description", "")
                        .param("assigneeId", userId.toString())
                        .param("dueDate", "2026-04-08")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: board-update"))
                // the answer goes to the list, not into the sheet the form was sent from
                .andExpect(header().string("HX-Retarget", "#todo-list"))
                .andExpect(header().string("HX-Reswap", "outerHTML"));

        assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已新增待辦");
        String fragment = body(result);
        assertThat(fragment)
                .contains("id=\"todo-list\"", "訂機票", ">0/1<")
                .doesNotContain("<html", "data-testid=\"app-shell\"");
        // the progress and the four tab counts are swapped by id, wherever they are
        assertThat(fragment.split("hx-swap-oob=\"true\"", -1)).hasSize(5 + 1);

        ArgumentCaptor<CreateTodoRequest> request = ArgumentCaptor.forClass(CreateTodoRequest.class);
        verify(todoService).createTodo(eq(tripId), request.capture(), eq(userId));
        assertThat(request.getValue().getTitle()).isEqualTo("訂機票");
        assertThat(request.getValue().getDescription()).isNull();
        assertThat(request.getValue().getAssigneeId()).isEqualTo(userId);
        assertThat(request.getValue().getDueDate()).isEqualTo(LocalDate.of(2026, 4, 8));
    }

    @Test
    @DisplayName("POST /todos without htmx - saves and redirects to the list with a message")
    void createTodo_plainForm_shouldRedirectWithMessage() throws Exception {
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        when(todoService.createTodo(eq(tripId), any(), eq(userId)))
                .thenReturn(todo(UUID.randomUUID(), "訂機票", TodoStatus.PENDING));

        mockMvc.perform(post(base()).param("title", "訂機票").with(oidcLogin()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(base()))
                .andExpect(flash().attribute("success", "已新增待辦"));
    }

    @Test
    @DisplayName("POST /todos with nothing to do, htmx - 200 with the form again; what was typed is kept")
    void createTodo_blankTitle_htmx_shouldReturnFormWithError() throws Exception {
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

        ResultActions result = mockMvc.perform(post(base())
                        .param("title", "   ")
                        .param("description", "線上買比較便宜")
                        .param("dueDate", "2026-04-08")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: editor"))
                .andExpect(header().doesNotExist("HX-Trigger"))
                .andExpect(header().doesNotExist("HX-Retarget"));

        assertThat(body(result))
                .contains("aria-invalid=\"true\"", "寫下要做的事")
                .contains("線上買比較便宜", "value=\"2026-04-08\"");
        verify(todoService, never()).createTodo(any(), any(), any());
    }

    @Test
    @DisplayName("POST /todos with nothing to do, without htmx - the page with the form open and the error")
    void createTodo_blankTitle_plainForm_shouldReturnPageWithOpenSheet() throws Exception {
        tripWithTodos();

        String page = body(mockMvc.perform(post(base()).param("title", "").with(oidcLogin()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/list")));

        assertThat(page).contains("open=\"open\"", "aria-invalid=\"true\"", "寫下要做的事");
        verify(todoService, never()).createTodo(any(), any(), any());
    }

    @Test
    @DisplayName("POST /todos with a title that is too long or a date that is not one - says so at the field")
    void createTodo_invalidFields_shouldSayWhatIsWrong() throws Exception {
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

        String fragment = body(mockMvc.perform(post(base())
                        .param("title", "長".repeat(201))
                        .param("dueDate", "下週五")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: editor")));

        assertThat(fragment)
                .contains("最多 200 個字", "請重新選一個日期")
                // never the exception's own words
                .doesNotContain("Failed to convert", "java.time");
        verify(todoService, never()).createTodo(any(), any(), any());
    }

    @Test
    @DisplayName("POST /todos as a viewer - 403, nothing is saved")
    void createTodo_viewer_shouldReturn403() throws Exception {
        asViewer();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

        mockMvc.perform(post(base()).param("title", "訂機票").header("HX-Request", "true").with(oidcLogin()).with(csrf()))
                .andExpect(status().isForbidden());

        verify(todoService, never()).createTodo(any(), any(), any());
    }

    @Test
    @DisplayName("POST /todos without a CSRF token - 403, nothing is saved")
    void createTodo_withoutCsrf_shouldReturn403() throws Exception {
        mockMvc.perform(post(base()).param("title", "訂機票").with(oidcLogin()))
                .andExpect(status().isForbidden());

        verify(todoService, never()).createTodo(any(), any(), any());
    }

    // ---- the form: edit ----

    @Test
    @DisplayName("GET /todos/{id}/edit with htmx - the form filled in, with progress and delete")
    void editTodo_htmx_shouldReturnFilledForm() throws Exception {
        UUID todoId = UUID.randomUUID();
        TodoResponse existing = todo(todoId, "訂機票", TodoStatus.IN_PROGRESS);
        existing.setDescription("比價三家");
        existing.setAssigneeId(userId);
        existing.setDueDate(LocalDate.of(2026, 4, 8));
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        when(todoService.getTodo(tripId, todoId, userId)).thenReturn(existing);

        String action = base() + "/" + todoId;
        String fragment = body(mockMvc.perform(get(action + "/edit").header("HX-Request", "true").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: editor")));

        assertThat(fragment)
                .contains("data-sheet-title=\"編輯待辦\"")
                .contains("action=\"" + action + "\"", "hx-post=\"" + action + "\"")
                .contains("value=\"訂機票\"", "比價三家", "value=\"2026-04-08\"")
                .contains("name=\"status\" value=\"IN_PROGRESS\"")
                .contains("value=\"" + userId + "\" selected")
                // deleting asks first, in the page's own dialog
                .contains("hx-post=\"" + action + "/delete\"", "hx-confirm=\"刪除這項待辦？\"", "data-confirm-danger")
                .doesNotContain("<html");
    }

    @Test
    @DisplayName("GET /todos/{id}/edit opened directly - the todo page with the form in the open sheet")
    void editTodo_direct_shouldReturnPageWithOpenSheet() throws Exception {
        UUID todoId = UUID.randomUUID();
        tripWithTodos(todo(todoId, "訂機票", TodoStatus.PENDING));
        when(todoService.getTodo(tripId, todoId, userId)).thenReturn(todo(todoId, "訂機票", TodoStatus.PENDING));

        String page = body(mockMvc.perform(get(base() + "/" + todoId + "/edit").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/list"))
                .andExpect(usesPageLayout(NAV_TRIP, "todos")));

        assertThat(page).contains("open=\"open\"", ">編輯待辦</h2>", "data-close-href=\"" + base() + "\"");
    }

    @Test
    @DisplayName("GET /todos/{id}/edit for a todo that does not exist - 404")
    void editTodo_notFound_shouldReturn404() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        when(todoService.getTodo(tripId, todoId, userId)).thenThrow(new ResourceNotFoundException("Todo", todoId.toString()));

        mockMvc.perform(get(base() + "/" + todoId + "/edit").header("HX-Request", "true").with(oidcLogin()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /todos/{id}/edit as a viewer - 403")
    void editTodo_viewer_shouldReturn403() throws Exception {
        asViewer();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

        mockMvc.perform(get(base() + "/" + UUID.randomUUID() + "/edit").header("HX-Request", "true").with(oidcLogin()))
                .andExpect(status().isForbidden());

        verify(todoService, never()).getTodo(any(), any(), any());
    }

    // ---- editing ----

    @Test
    @DisplayName("POST /todos/{id} with htmx - saves; an emptied assignee and date are removed")
    void updateTodo_htmx_shouldSaveAndCloseSheet() throws Exception {
        UUID todoId = UUID.randomUUID();
        tripWithTodos(todo(todoId, "訂機票與住宿", TodoStatus.COMPLETED));

        ResultActions result = mockMvc.perform(post(base() + "/" + todoId)
                        .param("title", "訂機票與住宿")
                        .param("description", "")
                        .param("assigneeId", "")
                        .param("dueDate", "")
                        .param("status", "COMPLETED")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: board-update"))
                .andExpect(header().string("HX-Retarget", "#todo-list"));

        assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已儲存待辦");

        ArgumentCaptor<UpdateTodoRequest> request = ArgumentCaptor.forClass(UpdateTodoRequest.class);
        verify(todoService).updateTodo(eq(tripId), eq(todoId), request.capture(), eq(userId));
        assertThat(request.getValue().getTitle()).isEqualTo("訂機票與住宿");
        assertThat(request.getValue().getDescription()).isEmpty();
        assertThat(request.getValue().getClearAssignee()).isTrue();
        assertThat(request.getValue().getClearDueDate()).isTrue();
        assertThat(request.getValue().getStatus()).isEqualTo(TodoStatus.COMPLETED);
    }

    @Test
    @DisplayName("POST /todos/{id} with nothing to do - 200 with the editing form again")
    void updateTodo_blankTitle_shouldReturnEditForm() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

        String fragment = body(mockMvc.perform(post(base() + "/" + todoId)
                        .param("title", "")
                        .param("status", "IN_PROGRESS")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: editor"))
                .andExpect(header().doesNotExist("HX-Trigger")));

        assertThat(fragment)
                .contains("data-sheet-title=\"編輯待辦\"", "寫下要做的事")
                .contains("hx-post=\"" + base() + "/" + todoId + "\"", "name=\"status\" value=\"IN_PROGRESS\"");
        verify(todoService, never()).updateTodo(any(), any(), any(), any());
    }

    @Test
    @DisplayName("POST /todos/{id} for a todo that does not exist - 404")
    void updateTodo_notFound_shouldReturn404() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        when(todoService.updateTodo(eq(tripId), eq(todoId), any(), eq(userId)))
                .thenThrow(new ResourceNotFoundException("Todo", todoId.toString()));

        mockMvc.perform(post(base() + "/" + todoId).param("title", "訂機票").header("HX-Request", "true")
                        .with(oidcLogin()).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST /todos/{id} as a viewer - 403, nothing is saved")
    void updateTodo_viewer_shouldReturn403() throws Exception {
        asViewer();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

        mockMvc.perform(post(base() + "/" + UUID.randomUUID()).param("title", "訂機票").header("HX-Request", "true")
                        .with(oidcLogin()).with(csrf()))
                .andExpect(status().isForbidden());

        verify(todoService, never()).updateTodo(any(), any(), any(), any());
    }

    // ---- deleting ----

    @Test
    @DisplayName("POST /todos/{id}/delete with htmx - deletes, answers with the list, closes the sheet")
    void deleteTodo_htmx_shouldReturnBoardAndCloseSheet() throws Exception {
        UUID todoId = UUID.randomUUID();
        tripWithTodos();

        ResultActions result = mockMvc.perform(post(base() + "/" + todoId + "/delete")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: board-update"))
                .andExpect(header().string("HX-Retarget", "#todo-list"))
                .andExpect(header().string("HX-Reswap", "outerHTML"));

        assertThat(sheetDoneMessage(result.andReturn())).isEqualTo("已刪除待辦");
        // the last one is gone: the list is the empty state again
        assertThat(body(result)).contains("id=\"todo-list\"", "data-testid=\"empty-state\"");
        verify(todoService).deleteTodo(tripId, todoId, userId);
    }

    @Test
    @DisplayName("POST /todos/{id}/delete without htmx - deletes and redirects with a message")
    void deleteTodo_plainForm_shouldRedirectWithMessage() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);

        mockMvc.perform(post(base() + "/" + todoId + "/delete").with(oidcLogin()).with(csrf()))
                .andExpect(redirectedUrl(base()))
                .andExpect(flash().attribute("success", "已刪除待辦"));

        verify(todoService).deleteTodo(tripId, todoId, userId);
    }

    @Test
    @DisplayName("POST /todos/{id}/delete as a viewer - 403")
    void deleteTodo_viewer_shouldReturn403() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        doThrow(new ForbiddenException("todo", "delete")).when(todoService).deleteTodo(tripId, todoId, userId);

        mockMvc.perform(post(base() + "/" + todoId + "/delete").header("HX-Request", "true").with(oidcLogin()).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /todos/{id}/delete for a todo that does not exist - 404")
    void deleteTodo_notFound_shouldReturn404() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(tripService.getTrip(tripId, userId)).thenReturn(testTrip);
        doThrow(new ResourceNotFoundException("Todo", todoId.toString())).when(todoService).deleteTodo(tripId, todoId, userId);

        mockMvc.perform(post(base() + "/" + todoId + "/delete").header("HX-Request", "true").with(oidcLogin()).with(csrf()))
                .andExpect(status().isNotFound());
    }

    // ---- ticking ----

    @Test
    @DisplayName("POST .../status with htmx - returns the list and the counters, not a page")
    void changeStatus_htmx_shouldReturnFragment() throws Exception {
        UUID todoId = UUID.randomUUID();
        TodoResponse updated = todo(todoId, "訂機票", TodoStatus.COMPLETED);
        when(todoService.updateTodo(eq(tripId), eq(todoId), any(), eq(userId))).thenReturn(updated);
        tripWithTodos(todo(UUID.randomUUID(), "換日幣", TodoStatus.PENDING), updated);

        String fragment = body(mockMvc.perform(post(base() + "/{todoId}/status", todoId)
                        .param("status", "COMPLETED")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("todo/fragments :: board-update"))
                // nothing to close: the tick is not in the sheet
                .andExpect(header().doesNotExist("HX-Trigger")));

        assertThat(fragment)
                .contains("id=\"todo-list\"", "data-testid=\"todo-row\"", "data-status=\"COMPLETED\"")
                .contains("id=\"todo-toggle-" + todoId + "\"")
                // one of two done
                .contains("id=\"todo-progress\"", ">1/2<")
                .contains("id=\"todo-count-all\"", "id=\"todo-count-pending\"",
                        "id=\"todo-count-in-progress\"", "id=\"todo-count-completed\"")
                // a fragment: no page shell around it
                .doesNotContain("<html", "data-testid=\"app-shell\"");
        // the progress and the four tab counts are swapped by id, wherever they are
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
                .thenReturn(todo(todoId, "訂機票", TodoStatus.COMPLETED));

        mockMvc.perform(post(base() + "/{todoId}/status", todoId)
                        .param("status", "COMPLETED")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(base()));
    }

    @Test
    @DisplayName("POST .../status as a viewer - 403")
    void changeStatus_viewer_shouldReturn403() throws Exception {
        UUID todoId = UUID.randomUUID();
        when(todoService.updateTodo(eq(tripId), eq(todoId), any(), eq(userId)))
                .thenThrow(new ForbiddenException("todo", "update"));

        mockMvc.perform(post(base() + "/{todoId}/status", todoId)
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

        mockMvc.perform(post(base() + "/{todoId}/status", todoId)
                        .param("status", "COMPLETED")
                        .header("HX-Request", "true")
                        .with(oidcLogin())
                        .with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST .../status with an unknown status - 400, nothing is changed")
    void changeStatus_unknownStatus_shouldReturn400() throws Exception {
        mockMvc.perform(post(base() + "/{todoId}/status", UUID.randomUUID())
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
        mockMvc.perform(post(base() + "/{todoId}/status", UUID.randomUUID())
                        .param("status", "COMPLETED")
                        .header("HX-Request", "true")
                        .with(oidcLogin()))
                .andExpect(status().isForbidden());

        verify(todoService, never()).updateTodo(any(), any(), any(), any());
    }
}
