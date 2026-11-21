package com.wego.service;

import com.wego.dto.response.TodoResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.TodoStatus;
import com.wego.service.TodoViewHelper.TodoBoard;
import com.wego.service.TodoViewHelper.TodoRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("TodoViewHelper")
class TodoViewHelperTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 4, 5);

    private final TodoViewHelper helper = new TodoViewHelper();

    private static TodoResponse todo(String title, TodoStatus status, LocalDate dueDate) {
        return TodoResponse.builder()
                .id(UUID.randomUUID())
                .title(title)
                .status(status)
                .dueDate(dueDate)
                .build();
    }

    private static TripResponse.MemberSummary member(UUID id, String name) {
        return TripResponse.MemberSummary.builder().userId(id).nickname(name).build();
    }

    @Test
    @DisplayName("counts the todos by progress, and the share that is done")
    void board_shouldCountByStatus() {
        TodoBoard board = helper.board(List.of(
                todo("訂機票", TodoStatus.COMPLETED, null),
                todo("換日幣", TodoStatus.PENDING, null),
                todo("買保險", TodoStatus.IN_PROGRESS, null),
                todo("訂餐廳", TodoStatus.PENDING, null)), List.of(), TODAY);

        assertThat(board.total()).isEqualTo(4);
        assertThat(board.completed()).isEqualTo(1);
        assertThat(board.pending()).isEqualTo(2);
        assertThat(board.inProgress()).isEqualTo(1);
        assertThat(board.total()).isEqualTo(board.completed() + board.pending() + board.inProgress());
        assertThat(board.share()).isEqualTo("0.25");
    }

    @Test
    @DisplayName("no todos: nothing done, and no division by zero")
    void board_empty_shouldHaveZeroShare() {
        TodoBoard board = helper.board(List.of(), null, TODAY);

        assertThat(board.rows()).isEmpty();
        assertThat(board.total()).isZero();
        assertThat(board.share()).isEqualTo("0");
    }

    @Test
    @DisplayName("keeps the order the service gave")
    void board_shouldKeepOrder() {
        TodoBoard board = helper.board(List.of(
                todo("一", TodoStatus.PENDING, null),
                todo("二", TodoStatus.COMPLETED, null),
                todo("三", TodoStatus.PENDING, null)), List.of(), TODAY);

        assertThat(board.rows()).extracting(TodoRow::title).containsExactly("一", "二", "三");
        assertThat(board.rows()).extracting(TodoRow::done).containsExactly(false, true, false);
    }

    @Test
    @DisplayName("overdue: due before the reader's today and not done")
    void board_overdue_shouldDependOnTodayAndStatus() {
        TodoBoard board = helper.board(List.of(
                todo("昨天到期", TodoStatus.PENDING, TODAY.minusDays(1)),
                todo("今天到期", TodoStatus.PENDING, TODAY),
                todo("明天到期", TodoStatus.IN_PROGRESS, TODAY.plusDays(1)),
                todo("過期但做完了", TodoStatus.COMPLETED, TODAY.minusDays(3)),
                todo("沒有期限", TodoStatus.PENDING, null)), List.of(), TODAY);

        assertThat(board.rows()).extracting(TodoRow::overdue).containsExactly(true, false, false, false, false);
        assertThat(board.rows()).extracting(TodoRow::due).containsExactly("04/04", "04/05", "04/06", "04/02", null);
    }

    @Test
    @DisplayName("the same day is overdue for a reader who is already in tomorrow")
    void board_overdue_shouldFollowTheReadersDay() {
        List<TodoResponse> todos = List.of(todo("今天到期", TodoStatus.PENDING, TODAY));

        assertThat(helper.board(todos, List.of(), TODAY).rows().get(0).overdue()).isFalse();
        assertThat(helper.board(todos, List.of(), TODAY.plusDays(1)).rows().get(0).overdue()).isTrue();
    }

    @Test
    @DisplayName("the assignee's colour is their place among the members")
    void board_assigneeTone_shouldFollowMemberOrder() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        TodoResponse mine = todo("訂機票", TodoStatus.PENDING, null);
        mine.setAssigneeId(second);
        mine.setAssigneeName("小明");
        TodoResponse nobody = todo("換日幣", TodoStatus.PENDING, null);
        TodoResponse stranger = todo("買保險", TodoStatus.PENDING, null);
        stranger.setAssigneeId(UUID.randomUUID());
        stranger.setAssigneeName("已離開的人");

        TodoBoard board = helper.board(List.of(mine, nobody, stranger),
                List.of(member(first, "小美"), member(second, "小明")), TODAY);

        assertThat(board.rows().get(0).assignee()).isEqualTo("小明");
        assertThat(board.rows().get(0).assigneeTone()).isEqualTo(1);
        assertThat(board.rows().get(1).assignee()).isNull();
        assertThat(board.rows().get(2).assigneeTone()).isZero();
    }

    @Test
    @DisplayName("a blank description is no note; a todo without a status counts as not started")
    void board_shouldTolerateMissingValues() {
        TodoResponse bare = todo("訂機票", null, null);
        bare.setDescription("   ");

        TodoBoard board = helper.board(List.of(bare), null, TODAY);

        assertThat(board.rows().get(0).note()).isNull();
        assertThat(board.rows().get(0).status()).isEqualTo(TodoStatus.PENDING);
        assertThat(board.pending()).isEqualTo(1);
    }
}
