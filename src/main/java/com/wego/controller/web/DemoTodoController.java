package com.wego.controller.web;

import com.wego.dto.response.TripResponse;
import com.wego.service.DemoDataProvider;
import com.wego.service.TodoViewHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.LocalDate;

/**
 * The todo page of the demo trip (no sign-in needed).
 *
 * The same template and the same view model as {@link TodoWebController#listTodos}; only
 * the todos come from {@link DemoDataProvider}.
 *
 * @contract
 *   - pre: No authentication required
 *   - post: Renders todo/list with the demo trip's todos
 *   - calls: DemoDataProvider, TodoViewHelper, ViewerTime
 */
@Controller
@RequestMapping("/demo/trip/todos")
@RequiredArgsConstructor
public class DemoTodoController extends DemoWebController {

    private final DemoDataProvider demoDataProvider;
    private final TodoViewHelper todoViewHelper;
    private final ViewerTime viewerTime;

    /**
     * @contract
     *   - post: returns todo/list with trip, board, members, canEdit, tripBase, isDemo
     *   - calledBy: GET /demo/trip/todos
     */
    @GetMapping
    public String listDemoTodos(HttpServletRequest request, Model model) {
        LocalDate today = viewerTime.today(request);
        DemoDataProvider demo = demoDataProvider.on(today);
        TripResponse trip = demo.getDemoTrip();

        addDemoTrip(model, trip);
        model.addAttribute("board", todoViewHelper.board(demo.getDemoTodos(), trip.getMembers(), today));

        return TodoWebController.LIST_VIEW;
    }
}
