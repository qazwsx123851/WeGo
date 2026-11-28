package com.wego.controller.web;

import com.wego.dto.request.TodoForm;
import com.wego.dto.request.UpdateTodoRequest;
import com.wego.dto.response.TodoResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.TodoStatus;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.security.CurrentUser;
import com.wego.security.UserPrincipal;
import com.wego.service.TodoService;
import com.wego.service.TodoViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.UUID;

/**
 * The todo page of a trip: the list, and adding, editing, ticking and deleting a todo.
 *
 * Adding and editing happen in the page's sheet and have their own addresses
 * (…/todos/new, …/todos/{id}/edit). Every handler answers two kinds of request:
 * <ul>
 *   <li>htmx (HX-Request header): the piece of the page that changes — the form for the
 *       sheet, or the list and its counters after a change;</li>
 *   <li>anything else (the address opened directly, a browser without JavaScript): the
 *       whole todo page, with the sheet already open where a form is shown, or a redirect
 *       to the list after a change.</li>
 * </ul>
 *
 * @contract
 *   - Requires authentication for all endpoints
 *   - A trip the user cannot open: redirect to the trip list with a message
 *   - Changing anything needs edit permission (otherwise ForbiddenException, 403)
 *   - calledBy: Web browser requests
 *   - calls: TodoService, TripService, UserService, TodoViewHelper, ViewerTime
 */
@Controller
@RequestMapping("/trips/{tripId}/todos")
@RequiredArgsConstructor
@Slf4j
public class TodoWebController extends BaseWebController {

    static final String LIST_VIEW = "todo/list";
    static final String FORM_FRAGMENT = "todo/fragments :: editor";
    static final String BOARD_FRAGMENT = "todo/fragments :: board-update";

    private static final String NEW_TITLE = "新增待辦";
    private static final String EDIT_TITLE = "編輯待辦";

    private final TodoService todoService;
    private final TodoViewHelper todoViewHelper;
    private final ViewerTime viewerTime;

    /**
     * The todo list of a trip.
     *
     * @contract
     *   - pre: user is authenticated and can view the trip
     *   - post: returns todo/list with trip, board, members, canEdit, tripBase
     *   - post: an open page asking again (X-WeGo-Refresh) gets the list and its counters
     *   - calls: TodoService#getTodosByTrip, TripService#getTrip
     *   - calledBy: GET /trips/{tripId}/todos
     */
    @GetMapping
    public String listTodos(@PathVariable UUID tripId,
                            @CurrentUser UserPrincipal principal,
                            HttpServletRequest request,
                            Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }

        addBoard(trip, user, request, model);
        return isRefresh(request) ? BOARD_FRAGMENT : LIST_VIEW;
    }

    /**
     * The form for a new todo.
     *
     * @contract
     *   - pre: user can edit the trip (otherwise ForbiddenException, 403)
     *   - post: htmx request: the form fragment, for the sheet
     *   - post: any other request: the todo page with the form in the open sheet
     *   - calledBy: GET /trips/{tripId}/todos/new
     */
    @GetMapping("/new")
    public String newTodo(@PathVariable UUID tripId,
                          @CurrentUser UserPrincipal principal,
                          HttpServletRequest request,
                          Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);

        model.addAttribute("todoForm", new TodoForm());
        return form(trip, user, null, request, model);
    }

    /**
     * Adds a todo.
     *
     * @contract
     *   - pre: user can edit the trip (otherwise ForbiddenException, 403)
     *   - post: the form is not valid: 200 with the form again — what was typed is kept and
     *           each problem is shown next to its field; nothing is saved
     *   - post: saved, htmx request: the list and its counters, and the signal that closes
     *           the sheet
     *   - post: saved, any other request: redirect to the list with a message
     *   - calls: TodoService#createTodo
     *   - calledBy: POST /trips/{tripId}/todos
     */
    @PostMapping
    public String createTodo(@PathVariable UUID tripId,
                             @Valid @ModelAttribute("todoForm") TodoForm todoForm,
                             BindingResult binding,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             HttpServletResponse response,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);

        if (binding.hasErrors()) {
            addFieldErrors(binding, model);
            return form(trip, user, null, request, model);
        }

        TodoResponse todo = todoService.createTodo(tripId, todoForm.toCreateRequest(), user.getId());
        log.info("Todo {} added to trip {} by user {}", todo.getId(), tripId, user.getId());
        return saved(trip, user, "已新增待辦", request, response, model);
    }

    /**
     * The form for editing a todo.
     *
     * @contract
     *   - pre: the todo belongs to the trip (otherwise ResourceNotFoundException, 404)
     *   - pre: user can edit the trip (otherwise ForbiddenException, 403)
     *   - post: htmx request: the form fragment filled with the todo, for the sheet
     *   - post: any other request: the todo page with that form in the open sheet
     *   - calls: TodoService#getTodo
     *   - calledBy: GET /trips/{tripId}/todos/{todoId}/edit
     */
    @GetMapping("/{todoId}/edit")
    public String editTodo(@PathVariable UUID tripId,
                           @PathVariable UUID todoId,
                           @CurrentUser UserPrincipal principal,
                           HttpServletRequest request,
                           Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);

        TodoResponse todo = todoService.getTodo(tripId, todoId, user.getId());
        model.addAttribute("todoForm", TodoForm.from(todo));
        return form(trip, user, todoId, request, model);
    }

    /**
     * Saves an edited todo.
     *
     * @contract
     *   - pre: the todo belongs to the trip (otherwise ResourceNotFoundException, 404)
     *   - pre: user can edit the trip (otherwise ForbiddenException, 403)
     *   - post: same answers as {@link #createTodo}
     *   - calls: TodoService#updateTodo
     *   - calledBy: POST /trips/{tripId}/todos/{todoId}
     */
    @PostMapping("/{todoId}")
    public String updateTodo(@PathVariable UUID tripId,
                             @PathVariable UUID todoId,
                             @Valid @ModelAttribute("todoForm") TodoForm todoForm,
                             BindingResult binding,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             HttpServletResponse response,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        requireEdit(trip, user);

        if (binding.hasErrors()) {
            addFieldErrors(binding, model);
            return form(trip, user, todoId, request, model);
        }

        todoService.updateTodo(tripId, todoId, todoForm.toUpdateRequest(), user.getId());
        log.info("Todo {} of trip {} edited by user {}", todoId, tripId, user.getId());
        return saved(trip, user, "已儲存待辦", request, response, model);
    }

    /**
     * Deletes a todo.
     *
     * @contract
     *   - pre: the todo belongs to the trip (otherwise ResourceNotFoundException, 404)
     *   - pre: user can edit the trip (otherwise ForbiddenException, 403)
     *   - post: the todo is gone
     *   - post: htmx request: the list and its counters, and the signal that closes the sheet
     *   - post: any other request: redirect to the list with a message
     *   - calls: TodoService#deleteTodo
     *   - calledBy: POST /trips/{tripId}/todos/{todoId}/delete
     */
    @PostMapping("/{todoId}/delete")
    public String deleteTodo(@PathVariable UUID tripId,
                             @PathVariable UUID todoId,
                             @CurrentUser UserPrincipal principal,
                             HttpServletRequest request,
                             HttpServletResponse response,
                             Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }
        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }

        todoService.deleteTodo(tripId, todoId, user.getId());
        log.info("Todo {} of trip {} deleted by user {}", todoId, tripId, user.getId());
        return saved(trip, user, "已刪除待辦", request, response, model);
    }

    /**
     * Ticks or unticks a todo from the list.
     *
     * @contract
     *   - pre: user is authenticated and can edit the trip (otherwise ForbiddenException, 403)
     *   - pre: the todo belongs to the trip (otherwise ResourceNotFoundException, 404)
     *   - post: the todo has the given status
     *   - post: htmx request: the list and its counters (todo/fragments :: board-update)
     *   - post: any other request: redirects to the list, so the form works without JavaScript
     *   - calls: TodoService#updateTodo, TodoService#getTodosByTrip
     *   - calledBy: POST /trips/{tripId}/todos/{todoId}/status
     */
    @PostMapping("/{todoId}/status")
    public String changeStatus(@PathVariable UUID tripId,
                               @PathVariable UUID todoId,
                               @RequestParam TodoStatus status,
                               @CurrentUser UserPrincipal principal,
                               HttpServletRequest request,
                               Model model) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return "redirect:/login";
        }

        UpdateTodoRequest update = UpdateTodoRequest.builder().status(status).build();
        todoService.updateTodo(tripId, todoId, update, user.getId());
        log.info("Todo {} of trip {} set to {} by user {}", todoId, tripId, status, user.getId());

        if (!isHtmx(request)) {
            return "redirect:" + tripBase(tripId) + "/todos";
        }

        TripResponse trip = loadTrip(tripId, user.getId());
        if (trip == null) {
            return tripNotFound();
        }
        addBoard(trip, user, request, model);
        return BOARD_FRAGMENT;
    }

    /** Where the pages of a trip start. Templates build every link and form action from it. */
    private static String tripBase(UUID tripId) {
        return "/trips/" + tripId;
    }

    /**
     * @contract
     *   - post: throws ForbiddenException unless the user is an owner or editor of the trip
     */
    private void requireEdit(TripResponse trip, User user) {
        if (!canEdit(findCurrentMember(trip, user.getId()))) {
            throw new ForbiddenException("No permission to edit this trip");
        }
    }

    /**
     * Adds what the todo page shows.
     *
     * @contract
     *   - post: model has trip, board, members, canEdit, tripBase
     *   - calls: TodoService#getTodosByTrip, TodoViewHelper#board, ViewerTime#today
     */
    private void addBoard(TripResponse trip, User user, HttpServletRequest request, Model model) {
        List<TodoResponse> todos = todoService.getTodosByTrip(trip.getId(), user.getId());

        model.addAttribute("trip", trip);
        model.addAttribute("board", todoViewHelper.board(todos, trip.getMembers(), viewerTime.today(request)));
        model.addAttribute("members", trip.getMembers());
        model.addAttribute("canEdit", canEdit(findCurrentMember(trip, user.getId())));
        model.addAttribute("tripBase", tripBase(trip.getId()));
    }

    /**
     * Answers with the form, new (todoId == null) or for editing.
     *
     * @contract
     *   - pre: model has todoForm
     *   - post: model has formAction, sheetTitle, editingId, members, tripBase
     *   - post: htmx request: the form fragment
     *   - post: any other request: the todo page with the form in the open sheet
     */
    private String form(TripResponse trip, User user, UUID todoId, HttpServletRequest request, Model model) {
        String base = tripBase(trip.getId());
        String title = todoId == null ? NEW_TITLE : EDIT_TITLE;

        model.addAttribute("formAction", todoId == null ? base + "/todos" : base + "/todos/" + todoId);
        model.addAttribute("editingId", todoId);
        model.addAttribute("members", trip.getMembers());
        model.addAttribute("tripBase", base);
        openSheet(model, FORM_FRAGMENT, title, base + "/todos");

        if (isHtmx(request)) {
            return FORM_FRAGMENT;
        }
        addBoard(trip, user, request, model);
        return LIST_VIEW;
    }

    /**
     * Answers after a todo was added, edited or deleted.
     *
     * @contract
     *   - post: htmx request: the list and its counters; the response retargets the swap to
     *           the list and carries the signal that closes the sheet and shows the message
     *   - post: any other request: redirect to the list with the message
     */
    private String saved(TripResponse trip, User user, String message,
                         HttpServletRequest request, HttpServletResponse response, Model model) {
        if (!isHtmx(request)) {
            return redirectWithSuccess(tripBase(trip.getId()) + "/todos", message);
        }
        addBoard(trip, user, request, model);
        response.setHeader("HX-Retarget", "#todo-list");
        response.setHeader("HX-Reswap", "outerHTML");
        sheetDone(response, message);
        return BOARD_FRAGMENT;
    }

    /**
     * Puts each field's problem where the form shows it: titleError, descriptionError,
     * dueDateError, assigneeError.
     *
     * @contract
     *   - post: one message per field, written for the person; a value of the wrong type
     *           (a date that is not a date) gets a fixed message, never the exception's text
     */
    private void addFieldErrors(BindingResult binding, Model model) {
        for (FieldError error : binding.getFieldErrors()) {
            String key = "assigneeId".equals(error.getField()) ? "assigneeError" : error.getField() + "Error";
            if (model.containsAttribute(key)) {
                continue;
            }
            boolean wrongType = error.isBindingFailure();
            String message = switch (error.getField()) {
                case "dueDate" -> "請重新選一個日期。";
                case "assigneeId" -> "請從名單裡重新選一位成員。";
                default -> wrongType ? "這一欄的內容無法辨識，請重新輸入。" : error.getDefaultMessage();
            };
            model.addAttribute(key, message);
        }
    }
}
