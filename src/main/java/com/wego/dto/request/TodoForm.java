package com.wego.dto.request;

import com.wego.dto.response.TodoResponse;
import com.wego.entity.TodoStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.UUID;

/**
 * The form for adding and editing a todo on the todo page (templates/todo/fragments.html,
 * `form`). One form serves both; an empty assignee or due date means "none".
 *
 * The messages are shown next to the field, so they say how to fix it.
 *
 * @contract
 *   - title: required, at most 200 characters
 *   - description: optional, at most 1000 characters
 *   - assigneeId: optional; when given, a member of the trip (checked by TodoService)
 *   - dueDate: optional, yyyy-MM-dd (what a date input sends)
 *   - status: used when editing only; null leaves the status as it is
 */
@Data
@NoArgsConstructor
public class TodoForm {

    @NotBlank(message = "寫下要做的事，例如「換日圓」。")
    @Size(max = 200, message = "最多 200 個字，請寫短一點。")
    private String title;

    @Size(max = 1000, message = "備註最多 1000 個字，請寫短一點。")
    private String description;

    private UUID assigneeId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dueDate;

    private TodoStatus status;

    /**
     * Fills the form with a todo, for editing.
     *
     * @contract
     *   - pre: todo != null
     *   - post: every field of the form has the todo's value
     */
    public static TodoForm from(TodoResponse todo) {
        TodoForm form = new TodoForm();
        form.setTitle(todo.getTitle());
        form.setDescription(todo.getDescription());
        form.setAssigneeId(todo.getAssigneeId());
        form.setDueDate(todo.getDueDate());
        form.setStatus(todo.getStatus());
        return form;
    }

    /**
     * The request that creates the todo.
     *
     * @contract
     *   - pre: the form is valid
     *   - post: the title has no surrounding spaces; a blank description is null
     */
    public CreateTodoRequest toCreateRequest() {
        return CreateTodoRequest.builder()
                .title(title.trim())
                .description(blankToNull(description))
                .assigneeId(assigneeId)
                .dueDate(dueDate)
                .build();
    }

    /**
     * The request that saves the edited todo.
     *
     * @contract
     *   - pre: the form is valid
     *   - post: an empty assignee or due date removes the one the todo had
     *   - post: an emptied description is saved as empty (null would leave the old text)
     */
    public UpdateTodoRequest toUpdateRequest() {
        return UpdateTodoRequest.builder()
                .title(title.trim())
                .description(description == null ? "" : description.trim())
                .assigneeId(assigneeId)
                .clearAssignee(assigneeId == null)
                .dueDate(dueDate)
                .clearDueDate(dueDate == null)
                .status(status)
                .build();
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
