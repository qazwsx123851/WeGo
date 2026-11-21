package com.wego.service;

import com.wego.dto.response.TodoResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.TodoStatus;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Turns the todos of a trip into what the todo page shows (templates/todo/list.html).
 *
 * The real page and the demo page both build their model here, so the same template works
 * for both; only where the todos come from differs.
 *
 * @contract
 *   - calledBy: TodoWebController, DemoTodoController
 */
@Component
public class TodoViewHelper {

    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("MM/dd");

    /** How many colours an avatar can have (components/card.css, data-tone 0 … 4). */
    private static final int AVATAR_TONES = 5;

    /**
     * One todo as the page shows it.
     *
     * @param id the todo
     * @param title what is to be done
     * @param note more about it, or null
     * @param status the stored status
     * @param done true when completed: the row is ticked
     * @param due the due date as 「04/08」, or null
     * @param overdue true when the due date has passed for the reader and the todo is not done
     * @param assignee the name of who does it, or null
     * @param assigneeTone the colour of the assignee's avatar: their place in the member list
     */
    public record TodoRow(UUID id, String title, String note, TodoStatus status, boolean done,
                          String due, boolean overdue, String assignee, int assigneeTone) {}

    /**
     * The todos of a trip and the numbers the page shows about them.
     *
     * @param rows the todos, in the order the service returned them
     * @param total how many there are
     * @param completed how many are done
     * @param pending how many have not been started
     * @param inProgress how many are under way
     * @param share completed / total as "0" … "1", for the progress bar; "0" when there are none
     */
    public record TodoBoard(List<TodoRow> rows, long total, long completed, long pending,
                            long inProgress, String share) {}

    /**
     * Builds the board for a trip.
     *
     * @contract
     *   - pre: todos != null, today != null
     *   - post: rows keep the order of todos
     *   - post: a todo is overdue only when it has a due date before today and is not completed;
     *           "today" is the reader's, not the server's
     *   - post: total == completed + pending + inProgress
     *
     * @param todos the trip's todos
     * @param members the trip's members, may be null
     * @param today the day it is for the reader
     * @return the board
     */
    public TodoBoard board(List<TodoResponse> todos, List<TripResponse.MemberSummary> members, LocalDate today) {
        List<TodoRow> rows = new ArrayList<>(todos.size());
        long completed = 0;
        long pending = 0;
        long inProgress = 0;

        for (TodoResponse todo : todos) {
            TodoStatus status = todo.getStatus() != null ? todo.getStatus() : TodoStatus.PENDING;
            boolean done = status == TodoStatus.COMPLETED;
            if (done) {
                completed++;
            } else if (status == TodoStatus.IN_PROGRESS) {
                inProgress++;
            } else {
                pending++;
            }

            LocalDate dueDate = todo.getDueDate();
            String note = todo.getDescription() != null && !todo.getDescription().isBlank()
                    ? todo.getDescription() : null;
            rows.add(new TodoRow(
                    todo.getId(),
                    todo.getTitle(),
                    note,
                    status,
                    done,
                    dueDate != null ? DUE.format(dueDate) : null,
                    dueDate != null && !done && dueDate.isBefore(today),
                    todo.getAssigneeName(),
                    toneOf(todo.getAssigneeId(), members)));
        }

        long total = rows.size();
        String share = total == 0 ? "0" : String.valueOf(Math.round(completed * 100.0 / total) / 100.0);
        return new TodoBoard(List.copyOf(rows), total, completed, pending, inProgress, share);
    }

    /**
     * The avatar colour of a member: their place in the member list, so a person has the
     * same colour wherever the trip shows them.
     *
     * @contract
     *   - post: 0 … 4; 0 for someone who is not in the list
     *   - calledBy: TodoViewHelper#board, TripOverviewViewHelper
     *
     * @param userId the member, may be null
     * @param members the trip's members, may be null
     * @return the tone
     */
    static int toneOf(UUID userId, List<TripResponse.MemberSummary> members) {
        if (userId == null || members == null) {
            return 0;
        }
        for (int i = 0; i < members.size(); i++) {
            if (userId.equals(members.get(i).getUserId())) {
                return i % AVATAR_TONES;
            }
        }
        return 0;
    }
}
