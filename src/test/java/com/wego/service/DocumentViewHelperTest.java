package com.wego.service;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.DocumentResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.dto.response.TripResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link DocumentViewHelper}: where a document is listed, what its row and its
 * sheet say, and what the upload form offers.
 */
@DisplayName("DocumentViewHelper")
class DocumentViewHelperTest {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final LocalDate START = LocalDate.of(2026, 4, 10); // a Friday
    private static final String BASE = "/trips/t1";

    private final DocumentViewHelper helper = new DocumentViewHelper();

    private TripResponse trip;
    private ActivityResponse airport;
    private ActivityResponse temple;
    private ActivityResponse tower;

    @BeforeEach
    void setUp() {
        trip = TripResponse.builder().id(UUID.randomUUID()).title("東京四天")
                .startDate(START).endDate(START.plusDays(3)).build();
        airport = stop(1, 0, "成田機場", LocalTime.of(9, 0));
        temple = stop(1, 1, "淺草寺", LocalTime.of(13, 30));
        tower = stop(3, 0, "東京鐵塔", null);
    }

    private ActivityResponse stop(int day, int order, String name, LocalTime start) {
        return ActivityResponse.builder().id(UUID.randomUUID()).day(day).sortOrder(order).startTime(start)
                .place(PlaceResponse.builder().name(name).build()).build();
    }

    private DocumentResponse doc(String name, String file, String mime, long size, String category, Integer day, UUID stopId) {
        return DocumentResponse.builder().id(UUID.randomUUID()).description(name).originalFileName(file).mimeType(mime)
                .fileSize(size).category(category).relatedDay(day).relatedActivityId(stopId)
                .uploadedBy(UUID.randomUUID()).uploadedByName("小明")
                .createdAt(Instant.parse("2026-04-01T02:00:00Z")).build();
    }

    private List<ActivityResponse> stops() {
        return List.of(tower, temple, airport);
    }

    @Nested
    @DisplayName("board")
    class BoardTests {

        @Test
        @DisplayName("nothing uploaded: no group, no space used")
        void empty() {
            DocumentViewHelper.Board board = helper.board(trip, List.of(), stops(), BASE, null, START);

            assertThat(board.count()).isZero();
            assertThat(board.groups()).isEmpty();
            assertThat(board.spacePercent()).isZero();
            assertThat(board.nearlyFull()).isFalse();
            assertThat(board.space()).isEqualTo("已用 0 B，上限 100 MB");
        }

        @Test
        @DisplayName("no documents and no stops given: taken as none")
        void nulls() {
            DocumentViewHelper.Board board = helper.board(trip, null, null, BASE, null, START);

            assertThat(board.count()).isZero();
            assertThat(board.groups()).isEmpty();
        }

        @Test
        @DisplayName("before the trip first, then day by day; within a day the whole day, then the stops in the order of the route")
        void order() {
            DocumentResponse towerTicket = doc("東京鐵塔門票", "tower.png", "image/png", 2048, "tickets", null, tower.getId());
            DocumentResponse templeNote = doc("淺草寺導覽", "guide.pdf", "application/pdf", 2048, "other", null, temple.getId());
            DocumentResponse hotel = doc("訂房確認", "hotel.pdf", "application/pdf", 2048, "reservations", 1, null);
            DocumentResponse express = doc("成田特快車票", "nex.png", "image/png", 2048, "tickets", null, airport.getId());
            DocumentResponse flight = doc("電子機票", "eticket.pdf", "application/pdf", 2048, "tickets", null, null);

            DocumentViewHelper.Board board = helper.board(trip,
                    List.of(towerTicket, templeNote, hotel, express, flight), stops(), BASE, null, START);

            assertThat(board.count()).isEqualTo(5);
            assertThat(board.groups()).extracting(DocumentViewHelper.Group::title)
                    .containsExactly("出發前", "第 1 天", "成田機場", "淺草寺", "東京鐵塔");
            assertThat(board.groups()).extracting(DocumentViewHelper.Group::when)
                    .containsExactly(null, "04/10 週五", "04/10 週五", "04/10 週五", "04/12 週日");
            assertThat(board.groups()).extracting(DocumentViewHelper.Group::key)
                    .containsExactly("before", "day-1", "stop-" + airport.getId(), "stop-" + temple.getId(), "stop-" + tower.getId());
        }

        @Test
        @DisplayName("documents of the same stop share a group, in the order given")
        void sameStop() {
            DocumentResponse first = doc("去程", "a.pdf", "application/pdf", 10, "tickets", null, airport.getId());
            DocumentResponse second = doc("回程", "b.pdf", "application/pdf", 10, "tickets", null, airport.getId());

            DocumentViewHelper.Board board = helper.board(trip, List.of(first, second), stops(), BASE, null, START);

            assertThat(board.groups()).hasSize(1);
            assertThat(board.groups().get(0).rows()).extracting(DocumentViewHelper.Row::title).containsExactly("去程", "回程");
        }

        @Test
        @DisplayName("a stop that is gone: under its day when the document has one, otherwise before the trip")
        void stopGone() {
            DocumentResponse withDay = doc("門票", "a.png", "image/png", 10, "tickets", 2, UUID.randomUUID());
            DocumentResponse without = doc("收據", "b.png", "image/png", 10, "receipts", null, UUID.randomUUID());

            DocumentViewHelper.Board board = helper.board(trip, List.of(withDay, without), stops(), BASE, null, START);

            assertThat(board.groups()).extracting(DocumentViewHelper.Group::title).containsExactly("出發前", "第 2 天");
        }

        @Test
        @DisplayName("a stop decides the day, whatever day the document itself names")
        void stopWins() {
            DocumentResponse ticket = doc("門票", "a.png", "image/png", 10, "tickets", 1, tower.getId());

            DocumentViewHelper.Board board = helper.board(trip, List.of(ticket), stops(), BASE, null, START);

            assertThat(board.groups()).extracting(DocumentViewHelper.Group::title).containsExactly("東京鐵塔");
            assertThat(board.groups().get(0).when()).isEqualTo("04/12 週日");
        }

        @Test
        @DisplayName("a day that is not a day (0, negative): before the trip")
        void badDay() {
            DocumentResponse zero = doc("a", "a.png", "image/png", 10, "other", 0, null);

            DocumentViewHelper.Board board = helper.board(trip, List.of(zero), stops(), BASE, null, START);

            assertThat(board.groups()).extracting(DocumentViewHelper.Group::key).containsExactly("before");
        }

        @Test
        @DisplayName("a row: the name it was given, kind, size and who uploaded it; the icon of its category; a link to the document")
        void row() {
            DocumentResponse ticket = doc("成田特快車票", "nex.png", "image/png", 1_258_291, "tickets", null, null);

            DocumentViewHelper.Row row = helper.board(trip, List.of(ticket), stops(), BASE, null, START)
                    .groups().get(0).rows().get(0);

            assertThat(row.title()).isEqualTo("成田特快車票");
            assertThat(row.sub()).isEqualTo("圖片　1.2 MB　小明上傳");
            assertThat(row.icon()).isEqualTo("ticket");
            assertThat(row.href()).isEqualTo(BASE + "/documents/" + ticket.getId());
            assertThat(row.fresh()).isFalse();
        }

        @Test
        @DisplayName("a document without a name is called after its file; without an uploader's name the row leaves that out")
        void nameless() {
            DocumentResponse scan = doc("  ", "scan-001.pdf", "application/pdf", 512, "other", null, null);
            scan.setUploadedByName(null);

            DocumentViewHelper.Row row = helper.board(trip, List.of(scan), stops(), BASE, null, START)
                    .groups().get(0).rows().get(0);

            assertThat(row.title()).isEqualTo("scan-001.pdf");
            assertThat(row.sub()).isEqualTo("PDF　512 B");
            assertThat(row.icon()).isEqualTo("file");
        }

        @Test
        @DisplayName("the document uploaded just now is marked")
        void fresh() {
            DocumentResponse old = doc("舊的", "a.pdf", "application/pdf", 10, "other", null, null);
            DocumentResponse added = doc("新的", "b.pdf", "application/pdf", 10, "other", null, null);

            List<DocumentViewHelper.Row> rows = helper.board(trip, List.of(added, old), stops(), BASE, added.getId(), START)
                    .groups().get(0).rows();

            assertThat(rows).extracting(DocumentViewHelper.Row::fresh).containsExactly(true, false);
        }

        @Test
        @DisplayName("the space: what is used against 100 MB; said to be running out from 80%")
        void space() {
            DocumentResponse big = doc("a", "a.pdf", "application/pdf", 79L * 1024 * 1024, "other", null, null);
            DocumentResponse more = doc("b", "b.pdf", "application/pdf", 1024 * 1024, "other", null, null);

            DocumentViewHelper.Board below = helper.board(trip, List.of(big), stops(), BASE, null, START);
            DocumentViewHelper.Board at = helper.board(trip, List.of(big, more), stops(), BASE, null, START);

            assertThat(below.space()).isEqualTo("已用 79 MB，上限 100 MB");
            assertThat(below.spacePercent()).isEqualTo(79);
            assertThat(below.nearlyFull()).isFalse();
            assertThat(at.spacePercent()).isEqualTo(80);
            assertThat(at.nearlyFull()).isTrue();
        }

        @Test
        @DisplayName("a little is never shown as nothing")
        void aLittle() {
            DocumentResponse small = doc("a", "a.pdf", "application/pdf", 2048, "other", null, null);

            assertThat(helper.board(trip, List.of(small), stops(), BASE, null, START).spacePercent()).isEqualTo(1);
        }

        @Test
        @DisplayName("a trip of another year: the dates carry the year")
        void anotherYear() {
            DocumentResponse hotel = doc("訂房確認", "hotel.pdf", "application/pdf", 10, "reservations", 1, null);

            DocumentViewHelper.Board board = helper.board(trip, List.of(hotel), stops(), BASE, null, LocalDate.of(2027, 1, 5));

            assertThat(board.groups().get(0).when()).isEqualTo("2026/04/10 週五");
        }
    }

    @Nested
    @DisplayName("detail")
    class DetailTests {

        @Test
        @DisplayName("a PDF for a stop: shown as a PDF, placed at the stop with its date, uploaded by whom and when in the reader's zone")
        void pdfAtStop() {
            DocumentResponse guide = doc("淺草寺導覽", "guide.pdf", "application/pdf", 348_160, "other", null, temple.getId());
            guide.setCreatedAt(Instant.parse("2026-03-31T17:30:00Z")); // 04/01 in Taipei

            DocumentViewHelper.Detail detail = helper.detail(trip, guide, stops(), "/file", START, TAIPEI);

            assertThat(detail.title()).isEqualTo("淺草寺導覽");
            assertThat(detail.kind()).isEqualTo("PDF");
            assertThat(detail.fileName()).isEqualTo("guide.pdf");
            assertThat(detail.size()).isEqualTo("340 KB");
            assertThat(detail.category()).isEqualTo("其他");
            assertThat(detail.place()).isEqualTo("淺草寺（04/10 週五）");
            assertThat(detail.uploaded()).isEqualTo("小明，2026/04/01");
            assertThat(detail.preview()).isEqualTo("pdf");
            assertThat(detail.fileHref()).isEqualTo("/file");
        }

        @Test
        @DisplayName("an image for a day; one for no day")
        void places() {
            DocumentResponse day = doc("車票", "a.jpg", "image/jpeg", 10, "tickets", 2, null);
            DocumentResponse none = doc("保單", "b.png", "image/png", 10, "other", null, null);

            assertThat(helper.detail(trip, day, stops(), "/f", START, TAIPEI).place()).isEqualTo("第 2 天（04/11 週六）");
            assertThat(helper.detail(trip, day, stops(), "/f", START, TAIPEI).preview()).isEqualTo("image");
            assertThat(helper.detail(trip, none, stops(), "/f", START, TAIPEI).place()).isEqualTo("出發前");
            assertThat(helper.detail(trip, none, stops(), "/f", START, TAIPEI).preview()).isEqualTo("image");
        }

        @Test
        @DisplayName("HEIC is an image a browser may not be able to show: no preview")
        void heic() {
            DocumentResponse photo = doc("收據", "IMG_0012.HEIC", "image/heic", 10, "receipts", null, null);

            DocumentViewHelper.Detail detail = helper.detail(trip, photo, stops(), "/f", START, TAIPEI);

            assertThat(detail.kind()).isEqualTo("圖片");
            assertThat(detail.preview()).isEqualTo("none");
            assertThat(detail.category()).isEqualTo("收據");
            assertThat(detail.icon()).isEqualTo("receipt");
        }

        @Test
        @DisplayName("who or when is missing: what is known is said; neither: nothing")
        void uploadedParts() {
            DocumentResponse noName = doc("a", "a.pdf", "application/pdf", 10, "other", null, null);
            noName.setUploadedByName(null);
            DocumentResponse noDay = doc("a", "a.pdf", "application/pdf", 10, "other", null, null);
            noDay.setCreatedAt(null);
            DocumentResponse neither = doc("a", "a.pdf", "application/pdf", 10, "other", null, null);
            neither.setUploadedByName(null);
            neither.setCreatedAt(null);

            assertThat(helper.detail(trip, noName, stops(), "/f", START, TAIPEI).uploaded()).isEqualTo("2026/04/01");
            assertThat(helper.detail(trip, noDay, stops(), "/f", START, TAIPEI).uploaded()).isEqualTo("小明");
            assertThat(helper.detail(trip, neither, stops(), "/f", START, TAIPEI).uploaded()).isNull();
        }
    }

    @Nested
    @DisplayName("the upload form")
    class FormTests {

        @Test
        @DisplayName("one entry per day; first the day itself, then its stops in the order of the route, with the time when there is one")
        void places() {
            List<DocumentViewHelper.PlaceDay> days = helper.places(trip, stops(), START);

            assertThat(days).extracting(DocumentViewHelper.PlaceDay::label)
                    .containsExactly("第 1 天　04/10 週五", "第 2 天　04/11 週六", "第 3 天　04/12 週日", "第 4 天　04/13 週一");
            assertThat(days.get(0).places()).extracting(DocumentViewHelper.Place::value)
                    .containsExactly("day:1", "stop:" + airport.getId(), "stop:" + temple.getId());
            assertThat(days.get(0).places()).extracting(DocumentViewHelper.Place::label)
                    .containsExactly("這一天，不指定哪一站", "09:00　成田機場", "13:30　淺草寺");
            assertThat(days.get(1).places()).extracting(DocumentViewHelper.Place::value).containsExactly("day:2");
            assertThat(days.get(2).places()).extracting(DocumentViewHelper.Place::label)
                    .containsExactly("這一天，不指定哪一站", "東京鐵塔");
        }

        @Test
        @DisplayName("a trip without dates has no days to choose")
        void noDates() {
            TripResponse undated = TripResponse.builder().id(UUID.randomUUID()).title("還沒決定").build();

            assertThat(helper.places(undated, stops(), START)).isEmpty();
        }

        @Test
        @DisplayName("what the form sent: a stop of the trip, a day of the trip, or before the trip")
        void where() {
            assertThat(helper.where("stop:" + temple.getId(), trip, stops()))
                    .isEqualTo(new DocumentViewHelper.Where(null, temple.getId()));
            assertThat(helper.where("day:4", trip, stops())).isEqualTo(new DocumentViewHelper.Where(4, null));
            assertThat(helper.where("", trip, stops())).isEqualTo(DocumentViewHelper.Where.BEFORE_THE_TRIP);
            assertThat(helper.where(null, trip, stops())).isEqualTo(DocumentViewHelper.Where.BEFORE_THE_TRIP);
        }

        @Test
        @DisplayName("a stop of another trip, a day the trip does not have, or nonsense: before the trip")
        void whereRefused() {
            DocumentViewHelper.Where before = DocumentViewHelper.Where.BEFORE_THE_TRIP;

            assertThat(helper.where("stop:" + UUID.randomUUID(), trip, stops())).isEqualTo(before);
            assertThat(helper.where("stop:not-an-id", trip, stops())).isEqualTo(before);
            assertThat(helper.where("day:5", trip, stops())).isEqualTo(before);
            assertThat(helper.where("day:0", trip, stops())).isEqualTo(before);
            assertThat(helper.where("day:two", trip, stops())).isEqualTo(before);
            assertThat(helper.where("tomorrow", trip, stops())).isEqualTo(before);
        }

        @Test
        @DisplayName("the category: one of the four, anything else is 「other」")
        void category() {
            assertThat(DocumentViewHelper.categoryOf("tickets")).isEqualTo("tickets");
            assertThat(DocumentViewHelper.categoryOf("receipts")).isEqualTo("receipts");
            assertThat(DocumentViewHelper.categoryOf("reservations")).isEqualTo("reservations");
            assertThat(DocumentViewHelper.categoryOf("other")).isEqualTo("other");
            assertThat(DocumentViewHelper.categoryOf("<script>")).isEqualTo("other");
            assertThat(DocumentViewHelper.categoryOf(null)).isEqualTo("other");
        }
    }

    @Nested
    @DisplayName("words")
    class WordTests {

        @Test
        @DisplayName("sizes: bytes, whole KB, MB with one decimal at most")
        void sizes() {
            assertThat(DocumentViewHelper.sizeOf(0)).isEqualTo("0 B");
            assertThat(DocumentViewHelper.sizeOf(1023)).isEqualTo("1023 B");
            assertThat(DocumentViewHelper.sizeOf(1024)).isEqualTo("1 KB");
            assertThat(DocumentViewHelper.sizeOf(1024 * 1024 - 1)).isEqualTo("1024 KB");
            assertThat(DocumentViewHelper.sizeOf(1024 * 1024)).isEqualTo("1 MB");
            assertThat(DocumentViewHelper.sizeOf(10L * 1024 * 1024)).isEqualTo("10 MB");
            assertThat(DocumentViewHelper.sizeOf(3_355_443)).isEqualTo("3.2 MB");
        }
    }
}
