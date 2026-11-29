package com.wego.dto.request;

import com.wego.dto.response.TodoResponse;
import com.wego.entity.TodoStatus;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("TodoForm")
class TodoFormTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    private static TodoForm form(String title) {
        TodoForm form = new TodoForm();
        form.setTitle(title);
        return form;
    }

    @Test
    @DisplayName("a title alone is enough")
    void titleAlone_isValid() {
        assertThat(validator.validate(form("換日圓"))).isEmpty();
    }

    @Test
    @DisplayName("no title, or only spaces: the message says what to write")
    void blankTitle_saysWhatToWrite() {
        for (String title : new String[] {null, "", "   "}) {
            Set<ConstraintViolation<TodoForm>> violations = validator.validate(form(title));
            assertThat(violations).extracting(ConstraintViolation::getMessage)
                    .containsExactly("寫下要做的事，例如「換日圓」。");
        }
    }

    @Test
    @DisplayName("200 characters fit in the title, 201 do not; 1000 fit in the note, 1001 do not")
    void lengths_areLimited() {
        assertThat(validator.validate(form("長".repeat(200)))).isEmpty();
        assertThat(validator.validate(form("長".repeat(201))))
                .extracting(violation -> violation.getPropertyPath().toString()).containsExactly("title");

        TodoForm note = form("換日圓");
        note.setDescription("長".repeat(1000));
        assertThat(validator.validate(note)).isEmpty();
        note.setDescription("長".repeat(1001));
        assertThat(validator.validate(note))
                .extracting(violation -> violation.getPropertyPath().toString()).containsExactly("description");
    }

    @Test
    @DisplayName("from: the form shows what the todo has")
    void from_copiesTheTodo() {
        UUID assignee = UUID.randomUUID();
        TodoResponse todo = TodoResponse.builder()
                .id(UUID.randomUUID())
                .title("訂機票")
                .description("比價三家")
                .assigneeId(assignee)
                .dueDate(LocalDate.of(2026, 4, 8))
                .status(TodoStatus.IN_PROGRESS)
                .build();

        TodoForm form = TodoForm.from(todo);

        assertThat(form.getTitle()).isEqualTo("訂機票");
        assertThat(form.getDescription()).isEqualTo("比價三家");
        assertThat(form.getAssigneeId()).isEqualTo(assignee);
        assertThat(form.getDueDate()).isEqualTo(LocalDate.of(2026, 4, 8));
        assertThat(form.getStatus()).isEqualTo(TodoStatus.IN_PROGRESS);
    }

    @Test
    @DisplayName("toCreateRequest: spaces around the title go; a blank note is no note")
    void toCreateRequest_tidiesTheText() {
        TodoForm form = form("  訂機票  ");
        form.setDescription("   ");

        CreateTodoRequest request = form.toCreateRequest();

        assertThat(request.getTitle()).isEqualTo("訂機票");
        assertThat(request.getDescription()).isNull();
        assertThat(request.getAssigneeId()).isNull();
        assertThat(request.getDueDate()).isNull();
    }

    @Test
    @DisplayName("toUpdateRequest: what was emptied is removed, not left as it was")
    void toUpdateRequest_clearsWhatWasEmptied() {
        TodoForm form = form(" 訂機票 ");
        form.setDescription(null);
        form.setStatus(TodoStatus.COMPLETED);

        UpdateTodoRequest request = form.toUpdateRequest();

        assertThat(request.getTitle()).isEqualTo("訂機票");
        assertThat(request.getDescription()).isEmpty();
        assertThat(request.getClearAssignee()).isTrue();
        assertThat(request.getClearDueDate()).isTrue();
        assertThat(request.getStatus()).isEqualTo(TodoStatus.COMPLETED);
    }

    @Test
    @DisplayName("toUpdateRequest: an assignee and a date that are given are kept")
    void toUpdateRequest_keepsWhatIsGiven() {
        UUID assignee = UUID.randomUUID();
        TodoForm form = form("訂機票");
        form.setDescription(" 比價三家 ");
        form.setAssigneeId(assignee);
        form.setDueDate(LocalDate.of(2026, 4, 8));

        UpdateTodoRequest request = form.toUpdateRequest();

        assertThat(request.getDescription()).isEqualTo("比價三家");
        assertThat(request.getAssigneeId()).isEqualTo(assignee);
        assertThat(request.getClearAssignee()).isFalse();
        assertThat(request.getDueDate()).isEqualTo(LocalDate.of(2026, 4, 8));
        assertThat(request.getClearDueDate()).isFalse();
        // No status chosen: the todo keeps the one it has
        assertThat(request.getStatus()).isNull();
    }
}
