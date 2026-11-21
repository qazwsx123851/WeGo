package com.wego.service;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.ExpenseResponse;
import com.wego.dto.response.TripResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.wego.entity.TodoStatus;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link DemoDataProvider} detail accessor methods.
 *
 * <p>Demo data is deterministic and entirely in-memory; no mocks required.
 */
class DemoDataProviderTest {

    private DemoDataProvider demoDataProvider;

    @BeforeEach
    void setUp() {
        demoDataProvider = new DemoDataProvider();
    }

    @Nested
    @DisplayName("getActivity(UUID)")
    class GetActivityTests {

        @Test
        @DisplayName("returns activity when ID exists in getAllDemoActivities()")
        void returnsActivity_whenIdExists() {
            UUID existingId = demoDataProvider.getAllDemoActivities().get(0).getId();

            Optional<ActivityResponse> result = demoDataProvider.getActivity(existingId);

            assertThat(result).isPresent();
            assertThat(result.get().getId()).isEqualTo(existingId);
        }

        @Test
        @DisplayName("returns empty when ID does not exist")
        void returnsEmpty_whenIdDoesNotExist() {
            UUID nonExistentId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");

            Optional<ActivityResponse> result = demoDataProvider.getActivity(nonExistentId);

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("returns empty when ID is null")
        void returnsEmpty_whenIdIsNull() {
            Optional<ActivityResponse> result = demoDataProvider.getActivity(null);

            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("getExpense(UUID)")
    class GetExpenseTests {

        @Test
        @DisplayName("returns expense when ID exists in getDemoExpenses()")
        void returnsExpense_whenIdExists() {
            UUID existingId = demoDataProvider.getDemoExpenses().get(0).getId();

            Optional<ExpenseResponse> result = demoDataProvider.getExpense(existingId);

            assertThat(result).isPresent();
            assertThat(result.get().getId()).isEqualTo(existingId);
        }

        @Test
        @DisplayName("returns empty when ID does not exist")
        void returnsEmpty_whenIdDoesNotExist() {
            UUID nonExistentId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");

            Optional<ExpenseResponse> result = demoDataProvider.getExpense(nonExistentId);

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("returns empty when ID is null")
        void returnsEmpty_whenIdIsNull() {
            Optional<ExpenseResponse> result = demoDataProvider.getExpense(null);

            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("getMember(UUID)")
    class GetMemberTests {

        @Test
        @DisplayName("returns member when userId exists in getDemoTrip().getMembers()")
        void returnsMember_whenUserIdExists() {
            UUID existingUserId = demoDataProvider.getDemoTrip().getMembers().get(0).getUserId();

            Optional<TripResponse.MemberSummary> result = demoDataProvider.getMember(existingUserId);

            assertThat(result).isPresent();
            assertThat(result.get().getUserId()).isEqualTo(existingUserId);
        }

        @Test
        @DisplayName("returns empty when userId does not exist")
        void returnsEmpty_whenUserIdDoesNotExist() {
            UUID nonExistentId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");

            Optional<TripResponse.MemberSummary> result = demoDataProvider.getMember(nonExistentId);

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("returns empty when userId is null")
        void returnsEmpty_whenIdIsNull() {
            Optional<TripResponse.MemberSummary> result = demoDataProvider.getMember(null);

            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("on(today): the trip always began the day before")
    class OnTests {

        private final LocalDate today = LocalDate.of(2027, 1, 1);

        @Test
        @DisplayName("the trip runs from yesterday to two days from now: today is its second day")
        void tripDates() {
            TripResponse trip = demoDataProvider.on(today).getDemoTrip();

            assertThat(trip.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 31));
            assertThat(trip.getEndDate()).isEqualTo(LocalDate.of(2027, 1, 3));
            assertThat(demoDataProvider.on(today).getDemoDates())
                    .containsExactly(LocalDate.of(2026, 12, 31), today, LocalDate.of(2027, 1, 2), LocalDate.of(2027, 1, 3));
        }

        @Test
        @DisplayName("expenses and stops are dated inside the trip")
        void datesInsideTheTrip() {
            DemoDataProvider demo = demoDataProvider.on(today);
            TripResponse trip = demo.getDemoTrip();

            assertThat(demo.getDemoExpenses()).allSatisfy(expense ->
                    assertThat(expense.getExpenseDate()).isBetween(trip.getStartDate(), trip.getEndDate()));
            assertThat(demo.getDemoExpensesByDate().keySet()).allSatisfy(date ->
                    assertThat(date).isBetween(trip.getStartDate(), trip.getEndDate()));
            assertThat(demo.getDemoActivitiesByDate().keySet()).containsExactlyElementsOf(demo.getDemoDates());
            assertThat(demo.getDemoPersonalExpenses()).isNotEmpty();
        }

        @Test
        @DisplayName("of the open todos one is overdue, one is due today, one later")
        void todosAroundToday() {
            var open = demoDataProvider.on(today).getDemoTodos().stream()
                    .filter(todo -> todo.getDueDate() != null)
                    .toList();

            assertThat(open).extracting(todo -> todo.getDueDate().compareTo(today))
                    .anyMatch(sign -> sign < 0)
                    .anyMatch(sign -> sign == 0)
                    .anyMatch(sign -> sign > 0);
            assertThat(open).allSatisfy(todo -> assertThat(todo.getStatus()).isNotEqualTo(TodoStatus.COMPLETED));
        }

        @Test
        @DisplayName("the assistant is told the same dates the pages show")
        void chatContext() {
            String context = demoDataProvider.on(today).getDemoTripContextForChat();

            assertThat(context).contains("2026-12-31 至 2027-01-03");
            assertThat(context).contains("Day 2 (1/1)");
            assertThat(context).doesNotContain("{").doesNotContain("4/10");
        }

        @Test
        @DisplayName("without a day the product's home time zone decides; the ids do not depend on the day")
        void withoutADay() {
            LocalDate home = LocalDate.now(ZoneId.of("Asia/Taipei"));
            LocalDate start = demoDataProvider.getDemoTrip().getStartDate();

            // Around midnight the day can change between the two readings
            assertThat(start).isBetween(home.minusDays(2), home);
            assertThat(demoDataProvider.on(today).getDemoTrip().getId()).isEqualTo(demoDataProvider.getDemoTrip().getId());
            assertThat(demoDataProvider.on(today).getAllDemoActivities().get(0).getId())
                    .isEqualTo(demoDataProvider.getAllDemoActivities().get(0).getId());
        }
    }
}
