package com.wego.service;

import com.wego.domain.trip.TripPhase;
import com.wego.dto.response.TripResponse;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * What the trip list shows (templates/trip/list.html): the reader's trips as boarding
 * passes, grouped by where each trip is in time for the reader.
 *
 * A trip has no place of departure or arrival, so the two ends of the pass are its first
 * and last day.
 *
 * @contract
 *   - calledBy: TripController
 */
@Component
public class TripListViewHelper {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM/dd");
    private static final String NO_DAY = "—";

    /**
     * One trip as a boarding pass (fragments/ui/card :: pass).
     *
     * @param id the trip's id
     * @param href where the card leads
     * @param title the trip's name
     * @param fromCode the first day: 「12/04」
     * @param fromNote 「週五出發」
     * @param toCode the last day: 「12/07」
     * @param toNote 「週一回程」
     * @param year 「2027 年」 when the trip does not start in the reader's current year, else null
     * @param length 「4 天 3 夜」; 「當天來回」 for a trip of one day
     * @param spoken the two ends in words, for the card's name: 「12/04 週五出發，12/07 週一回程」
     * @param state upcoming, ongoing or ended: where the plane is
     * @param tag 「還有 12 天」「明天出發」「第 2 天」「已結束」
     * @param tagTone the tag's tone; null for the neutral one
     * @param members the members' names, in the trip's order
     */
    public record Card(UUID id, String href, String title, String fromCode, String fromNote, String toCode,
                       String toNote, String year, String length, String spoken, String state, String tag,
                       String tagTone, List<String> members) {}

    /**
     * The trips of one phase.
     *
     * @param key ongoing, upcoming or ended
     * @param title 「進行中」「即將出發」「已結束」
     * @param cards the trips, the one that matters soonest first
     */
    public record Group(String key, String title, List<Card> cards) {}

    /**
     * The page.
     *
     * @param groups the groups that have trips: under way, then coming up, then over
     * @param total how many trips there are
     */
    public record TripList(List<Group> groups, int total) {}

    /**
     * Groups the reader's trips.
     *
     * @contract
     *   - pre: today != null (the reader's day: ViewerTime)
     *   - post: groups are in the order under way, coming up, over; an empty group is left out
     *   - post: trips under way end soonest first; trips coming up start soonest first;
     *           trips that are over ended latest first
     *   - post: a trip on its first or last day is under way
     *
     * @param trips the reader's trips, may be null
     * @param today the day it is for the reader
     * @return the list
     */
    public TripList build(List<TripResponse> trips, LocalDate today) {
        List<TripResponse> all = trips != null ? trips : List.of();
        List<TripResponse> ongoing = new ArrayList<>();
        List<TripResponse> upcoming = new ArrayList<>();
        List<TripResponse> ended = new ArrayList<>();
        for (TripResponse trip : all) {
            switch (TripPhase.of(trip.getStartDate(), trip.getEndDate(), today)) {
                case DURING -> ongoing.add(trip);
                case BEFORE -> upcoming.add(trip);
                case AFTER -> ended.add(trip);
            }
        }
        ongoing.sort(Comparator.comparing(TripListViewHelper::lastDay, Comparator.nullsLast(Comparator.naturalOrder())));
        upcoming.sort(Comparator.comparing(TripResponse::getStartDate, Comparator.nullsLast(Comparator.naturalOrder())));
        ended.sort(Comparator.comparing(TripListViewHelper::lastDay, Comparator.nullsLast(Comparator.reverseOrder())));

        List<Group> groups = new ArrayList<>();
        add(groups, "ongoing", "進行中", ongoing, TripPhase.DURING, today);
        add(groups, "upcoming", "即將出發", upcoming, TripPhase.BEFORE, today);
        add(groups, "ended", "已結束", ended, TripPhase.AFTER, today);
        return new TripList(List.copyOf(groups), all.size());
    }

    private void add(List<Group> groups, String key, String title, List<TripResponse> trips, TripPhase phase,
                     LocalDate today) {
        if (!trips.isEmpty()) {
            groups.add(new Group(key, title, trips.stream().map(trip -> card(trip, phase, today)).toList()));
        }
    }

    /**
     * One trip as a boarding pass that leads somewhere other than the trip's own page: the
     * sample trip on the landing page.
     *
     * @contract
     *   - pre: trip != null, today != null, href != null
     *   - post: the same card the list would show for this trip, with href as given
     *   - calledBy: HomeController
     */
    public Card card(TripResponse trip, LocalDate today, String href) {
        Card card = card(trip, TripPhase.of(trip.getStartDate(), trip.getEndDate(), today), today);
        return new Card(card.id(), href, card.title(), card.fromCode(), card.fromNote(), card.toCode(), card.toNote(),
                card.year(), card.length(), card.spoken(), card.state(), card.tag(), card.tagTone(), card.members());
    }

    private Card card(TripResponse trip, TripPhase phase, LocalDate today) {
        LocalDate first = trip.getStartDate();
        LocalDate last = lastDay(trip);
        String fromNote = first != null ? weekday(first) + "出發" : "還沒決定";
        String toNote = last != null ? weekday(last) + "回程" : "還沒決定";
        String fromCode = first != null ? DAY.format(first) : NO_DAY;
        String toCode = last != null ? DAY.format(last) : NO_DAY;
        String spoken = first != null
                ? fromCode + " " + fromNote + "，" + toCode + " " + toNote
                : "日期還沒決定";
        List<String> members = trip.getMembers() == null ? List.of()
                : trip.getMembers().stream().map(MemberViewHelper::nameOf).toList();
        return new Card(trip.getId(), "/trips/" + trip.getId(), trip.getTitle(), fromCode, fromNote, toCode, toNote,
                first != null && first.getYear() != today.getYear() ? first.getYear() + " 年" : null,
                length(first, last), spoken, state(phase), tag(phase, first, today), tone(phase), members);
    }

    private static LocalDate lastDay(TripResponse trip) {
        return trip.getEndDate() != null ? trip.getEndDate() : trip.getStartDate();
    }

    private static String weekday(LocalDate day) {
        return day.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.TAIWAN);
    }

    private static String length(LocalDate first, LocalDate last) {
        if (first == null || last == null) {
            return null;
        }
        long nights = ChronoUnit.DAYS.between(first, last);
        return nights <= 0 ? "當天來回" : (nights + 1) + " 天 " + nights + " 夜";
    }

    private static String state(TripPhase phase) {
        return switch (phase) {
            case BEFORE -> "upcoming";
            case DURING -> "ongoing";
            case AFTER -> "ended";
        };
    }

    private static String tag(TripPhase phase, LocalDate first, LocalDate today) {
        return switch (phase) {
            case BEFORE -> {
                if (first == null) {
                    yield "還沒決定日期";
                }
                long days = ChronoUnit.DAYS.between(today, first);
                yield days == 1 ? "明天出發" : "還有 " + days + " 天";
            }
            case DURING -> "第 " + (ChronoUnit.DAYS.between(first, today) + 1) + " 天";
            case AFTER -> "已結束";
        };
    }

    private static String tone(TripPhase phase) {
        return switch (phase) {
            case BEFORE -> "accent";
            case DURING -> "pos";
            case AFTER -> null;
        };
    }
}
