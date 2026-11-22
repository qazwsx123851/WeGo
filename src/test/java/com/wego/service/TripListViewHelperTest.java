package com.wego.service;

import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for TripListViewHelper: how the trip list groups and words the reader's trips.
 */
class TripListViewHelperTest {

    /** A Sunday. */
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);

    private final TripListViewHelper helper = new TripListViewHelper();

    private static TripResponse trip(String title, LocalDate start, LocalDate end, String... members) {
        return TripResponse.builder().id(UUID.randomUUID()).title(title).startDate(start).endDate(end)
                .members(java.util.Arrays.stream(members)
                        .map(name -> TripResponse.MemberSummary.builder()
                                .userId(UUID.randomUUID()).nickname(name).role(Role.EDITOR).build())
                        .toList())
                .build();
    }

    private TripListViewHelper.Card only(TripResponse trip) {
        return helper.build(List.of(trip), TODAY).groups().get(0).cards().get(0);
    }

    @Nested
    @DisplayName("groups")
    class GroupTests {

        @Test
        @DisplayName("under way, then coming up, then over; a group with nothing in it is left out")
        void groups_order() {
            TripListViewHelper.TripList list = helper.build(List.of(
                    trip("過去", TODAY.minusDays(30), TODAY.minusDays(27)),
                    trip("之後", TODAY.plusDays(12), TODAY.plusDays(15)),
                    trip("現在", TODAY.minusDays(1), TODAY.plusDays(2))), TODAY);

            assertThat(list.total()).isEqualTo(3);
            assertThat(list.groups()).extracting(TripListViewHelper.Group::key)
                    .containsExactly("ongoing", "upcoming", "ended");
            assertThat(list.groups()).extracting(TripListViewHelper.Group::title)
                    .containsExactly("進行中", "即將出發", "已結束");

            TripListViewHelper.TripList later = helper.build(List.of(trip("之後", TODAY.plusDays(1), TODAY.plusDays(2))), TODAY);
            assertThat(later.groups()).extracting(TripListViewHelper.Group::key).containsExactly("upcoming");
        }

        @Test
        @DisplayName("the first and the last day of a trip are under way; the day after is over")
        void groups_edges() {
            assertThat(helper.build(List.of(trip("首日", TODAY, TODAY.plusDays(3))), TODAY).groups().get(0).key())
                    .isEqualTo("ongoing");
            assertThat(helper.build(List.of(trip("末日", TODAY.minusDays(3), TODAY)), TODAY).groups().get(0).key())
                    .isEqualTo("ongoing");
            assertThat(helper.build(List.of(trip("昨天結束", TODAY.minusDays(3), TODAY.minusDays(1))), TODAY).groups().get(0).key())
                    .isEqualTo("ended");
            assertThat(helper.build(List.of(trip("明天開始", TODAY.plusDays(1), TODAY.plusDays(3))), TODAY).groups().get(0).key())
                    .isEqualTo("upcoming");
        }

        @Test
        @DisplayName("what matters soonest comes first: ending soonest, starting soonest, ended latest")
        void groups_sorted() {
            TripListViewHelper.TripList list = helper.build(List.of(
                    trip("進行中・晚結束", TODAY.minusDays(2), TODAY.plusDays(5)),
                    trip("進行中・早結束", TODAY.minusDays(1), TODAY.plusDays(1)),
                    trip("晚出發", TODAY.plusDays(40), TODAY.plusDays(44)),
                    trip("早出發", TODAY.plusDays(3), TODAY.plusDays(4)),
                    trip("很久以前", TODAY.minusDays(300), TODAY.minusDays(297)),
                    trip("上週", TODAY.minusDays(9), TODAY.minusDays(6))), TODAY);

            assertThat(list.groups().get(0).cards()).extracting(TripListViewHelper.Card::title)
                    .containsExactly("進行中・早結束", "進行中・晚結束");
            assertThat(list.groups().get(1).cards()).extracting(TripListViewHelper.Card::title)
                    .containsExactly("早出發", "晚出發");
            assertThat(list.groups().get(2).cards()).extracting(TripListViewHelper.Card::title)
                    .containsExactly("上週", "很久以前");
        }

        @Test
        @DisplayName("no trips, or none given: no groups")
        void groups_none() {
            assertThat(helper.build(List.of(), TODAY).groups()).isEmpty();
            assertThat(helper.build(null, TODAY).total()).isZero();
        }
    }

    @Nested
    @DisplayName("card")
    class CardTests {

        @Test
        @DisplayName("the two ends of the pass are the first and the last day, with their weekdays")
        void card_ends() {
            TripListViewHelper.Card card = only(trip("東京", LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 7), "小明", "美香"));

            assertThat(card.fromCode()).isEqualTo("12/04");
            assertThat(card.fromNote()).isEqualTo("週五出發");
            assertThat(card.toCode()).isEqualTo("12/07");
            assertThat(card.toNote()).isEqualTo("週一回程");
            assertThat(card.spoken()).isEqualTo("12/04 週五出發，12/07 週一回程");
            assertThat(card.length()).isEqualTo("4 天 3 夜");
            assertThat(card.year()).isNull();
            assertThat(card.href()).isEqualTo("/trips/" + card.id());
            assertThat(card.members()).containsExactly("小明", "美香");
        }

        @Test
        @DisplayName("a trip in another year says which")
        void card_year() {
            assertThat(only(trip("明年", LocalDate.of(2027, 3, 15), LocalDate.of(2027, 3, 19))).year()).isEqualTo("2027 年");
            assertThat(only(trip("去年", LocalDate.of(2025, 12, 30), LocalDate.of(2026, 1, 2))).year()).isEqualTo("2025 年");
        }

        @Test
        @DisplayName("a trip of one day is 當天來回")
        void card_oneDay() {
            assertThat(only(trip("一日", TODAY.plusDays(5), TODAY.plusDays(5))).length()).isEqualTo("當天來回");
        }

        @Test
        @DisplayName("the tag: days to go, tomorrow, which day it is, over")
        void card_tag() {
            TripListViewHelper.Card far = only(trip("之後", TODAY.plusDays(12), TODAY.plusDays(15)));
            assertThat(far.tag()).isEqualTo("還有 12 天");
            assertThat(far.tagTone()).isEqualTo("accent");
            assertThat(far.state()).isEqualTo("upcoming");

            assertThat(only(trip("明天", TODAY.plusDays(1), TODAY.plusDays(3))).tag()).isEqualTo("明天出發");

            TripListViewHelper.Card now = only(trip("現在", TODAY.minusDays(1), TODAY.plusDays(2)));
            assertThat(now.tag()).isEqualTo("第 2 天");
            assertThat(now.tagTone()).isEqualTo("pos");
            assertThat(now.state()).isEqualTo("ongoing");
            assertThat(only(trip("首日", TODAY, TODAY.plusDays(2))).tag()).isEqualTo("第 1 天");

            TripListViewHelper.Card past = only(trip("過去", TODAY.minusDays(9), TODAY.minusDays(6)));
            assertThat(past.tag()).isEqualTo("已結束");
            assertThat(past.tagTone()).isNull();
            assertThat(past.state()).isEqualTo("ended");
        }

        @Test
        @DisplayName("a trip without dates or members is still a card")
        void card_bare() {
            TripResponse bare = TripResponse.builder().id(UUID.randomUUID()).title("還沒排").build();

            TripListViewHelper.Card card = only(bare);

            assertThat(card.fromCode()).isEqualTo("—");
            assertThat(card.spoken()).isEqualTo("日期還沒決定");
            assertThat(card.length()).isNull();
            assertThat(card.tag()).isEqualTo("還沒決定日期");
            assertThat(card.state()).isEqualTo("upcoming");
            assertThat(card.members()).isEmpty();
        }
    }
}
