package com.wego.controller.web;

import com.wego.dto.request.UpdateTodoRequest;
import com.wego.dto.response.TodoResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.TodoStatus;
import com.wego.entity.User;
import com.wego.service.TodoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

import java.util.UUID;

/**
 * Controller for Todo-related web pages.
 *
 * @contract
 *   - Handles todo list page for trips
 *   - Handles the status change made from that page: an htmx request gets the changed
 *     pieces of the page (todo/fragments), any other request is redirected to the list
 *   - Requires authentication for all endpoints
 *   - Validates user has permission to view trip todos
 *   - calledBy: Web browser requests
 *   - calls: TodoService, TripService, UserService
 */
@Controller
@RequestMapping("/trips/{tripId}/todos")
@RequiredArgsConstructor
@Slf4j
public class TodoWebController extends BaseWebController {

    private final TodoService todoService;

    /**
     * List all todos for a trip.
     *
     * @contract
     *   - pre: user is authenticated
     *   - pre: user has view permission on the trip
     *   - post: returns todo/list template with todos, trip, members, and stats
     *   - calls: TodoService#getTodosByTrip, TodoService#getTodoStats, TripService#getTrip
     *   - calledBy: GET /trips/{tripId}/todos
     *
     * @param tripId The trip ID
     * @param principal The authenticated user
     * @param model The view model
     * @return The todo list template view name
     */
    @GetMapping
    public String listTodos(@PathVariable UUID tripId,
                           @CurrentUser UserPrincipal principal,
                           Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }

        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return "redirect:/dashboard?error=trip_not_found";
        }

        // Get todos and compute stats from the list (avoids separate stats query)
        List<TodoResponse> todos = todoService.getTodosByTrip(tripId, user.getId());

        // Find current member's role
        TripResponse.MemberSummary currentMember = findCurrentMember(trip, user.getId());
        boolean canEdit = canEdit(currentMember);

        // Add data to model
        model.addAttribute("trip", trip);
        model.addAttribute("todos", todos);
        model.addAttribute("members", trip.getMembers());
        addCounts(todos, model);
        model.addAttribute("canEdit", canEdit);
        model.addAttribute("currentMember", currentMember);
        model.addAttribute("name", user.getNickname());
        model.addAttribute("picture", user.getAvatarUrl());

        return "todo/list";
    }

    /**
     * Change the status of one todo from the list page.
     *
     * @contract
     *   - pre: user is authenticated and can edit the trip (otherwise ForbiddenException, 403)
     *   - pre: the todo belongs to the trip (otherwise ResourceNotFoundException, 404)
     *   - post: the todo has the given status
     *   - post: htmx request (HX-Request header): returns the fragment todo/fragments ::
     *           status-update — the changed row and the counters — for a partial update
     *   - post: any other request: redirects to the list, so the form works without JavaScript
     *   - calls: TodoService#updateTodo, TodoService#getTodosByTrip
     *   - calledBy: POST /trips/{tripId}/todos/{todoId}/status
     *
     * @param tripId The trip ID
     * @param todoId The todo ID
     * @param status The status to set
     * @param htmxRequest "true" when htmx sent the request
     * @param principal The authenticated user
     * @param model The view model
     * @return The fragment for htmx, or a redirect to the list
     */
    @PostMapping("/{todoId}/status")
    public String changeStatus(@PathVariable UUID tripId,
                               @PathVariable UUID todoId,
                               @RequestParam TodoStatus status,
                               @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
                               @CurrentUser UserPrincipal principal,
                               Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }

        UpdateTodoRequest request = UpdateTodoRequest.builder().status(status).build();
        TodoResponse todo = todoService.updateTodo(tripId, todoId, request, user.getId());
        log.info("Todo {} of trip {} set to {} by user {}", todoId, tripId, status, user.getId());

        if (!"true".equals(htmxRequest)) {
            return "redirect:/trips/" + tripId + "/todos";
        }

        model.addAttribute("todo", todo);
        // updateTodo succeeded, so the user can edit
        model.addAttribute("canEdit", true);
        addCounts(todoService.getTodosByTrip(tripId, user.getId()), model);

        return "todo/fragments :: status-update";
    }

    /**
     * Adds the numbers shown in the page header and on the filter tabs.
     *
     * @contract
     *   - post: model has totalTodos, completedTodos, pendingTodos, inProgressTodos
     */
    private void addCounts(List<TodoResponse> todos, Model model) {
        model.addAttribute("totalTodos", (long) todos.size());
        model.addAttribute("completedTodos", todos.stream().filter(t -> t.getStatus() == TodoStatus.COMPLETED).count());
        model.addAttribute("pendingTodos", todos.stream().filter(t -> t.getStatus() == TodoStatus.PENDING).count());
        model.addAttribute("inProgressTodos", todos.stream().filter(t -> t.getStatus() == TodoStatus.IN_PROGRESS).count());
    }

}
