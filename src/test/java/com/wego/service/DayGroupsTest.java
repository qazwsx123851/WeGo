package com.wego.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("DayGroups: a list under the days its items belong to")
class DayGroupsTest {

    private record Item(String name, LocalDate day) {}

    private static final LocalDate TODAY = LocalDate.of(2026, 4, 12);

    private static String shown(String heading, List<Item> items) {
        return heading + ": " + items.stream().map(Item::name).toList();
    }

    @Test
    @DisplayName("newest day first, items in the order they came, what has no day last")
    void grouped() {
        List<Item> items = List.of(
                new Item("拉麵", LocalDate.of(2026, 4, 10)),
                new Item("車票", null),
                new Item("門票", LocalDate.of(2026, 4, 11)),
                new Item("咖啡", LocalDate.of(2026, 4, 10)));

        assertThat(DayGroups.of(items, Item::day, TODAY, DayGroupsTest::shown)).containsExactly(
                "04/11 週六: [門票]",
                "04/10 週五: [拉麵, 咖啡]",
                "沒有日期: [車票]");
    }

    @Test
    @DisplayName("nothing to show: no groups, and no empty 「沒有日期」")
    void empty() {
        assertThat(DayGroups.of(List.<Item>of(), Item::day, TODAY, DayGroupsTest::shown)).isEmpty();
        assertThat(DayGroups.of(List.of(new Item("拉麵", TODAY)), Item::day, TODAY, DayGroupsTest::shown))
                .containsExactly("04/12 週日: [拉麵]");
    }

    @Test
    @DisplayName("a day in another year is written with its year")
    void anotherYear() {
        assertThat(DayGroups.heading(LocalDate.of(2025, 12, 31), TODAY)).isEqualTo("2025/12/31 週三");
        assertThat(DayGroups.heading(LocalDate.of(2026, 1, 1), TODAY)).isEqualTo("01/01 週四");
        assertThat(DayGroups.heading(LocalDate.of(2025, 12, 31), null)).isEqualTo("12/31 週三");
    }
}
