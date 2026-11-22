package com.wego.service;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.DocumentResponse;
import com.wego.dto.response.DocumentWithTripResponse;
import com.wego.dto.response.TripResponse;
import com.wego.dto.response.TripSummary;
import com.wego.entity.Document;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Turns a trip's documents into what the document page shows (templates/document/list.html
 * and document/fragments.html): the documents under the stop or the day they are needed
 * at, a document's details, and the choices of the upload form.
 *
 * The product's controller and the sample trip's use the same methods; only where the
 * documents come from differs. The overview's 「今天要用的文件」 names a document the same
 * way ({@link #titleOf}, {@link #kindOf}).
 *
 * The document page across trips (templates/document/global-overview.html) lists the same
 * rows trip by trip ({@link #library}).
 *
 * @contract
 *   - invariant: no method reads the clock, the request or a repository
 *   - calledBy: DocumentWebController, DemoDocumentController, GlobalDocumentController,
 *               TripOverviewViewHelper
 */
@Component
public class DocumentViewHelper {

    /** What the page calls the documents that belong to no day. */
    public static final String BEFORE = "出發前";

    /** From this share of the trip's space on, the page says that it is running out. */
    static final int NEARLY_FULL_PERCENT = 80;

    /** How many documents of a trip the page across trips shows before it links to the rest. */
    static final int SHELF_SIZE = 5;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter UPLOADED = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    /** The formats a browser can show inside the page. */
    private static final Set<String> SHOWN_AS_IMAGE = Set.of("image/jpeg", "image/png");

    /**
     * The page.
     *
     * @param count how many documents the trip has
     * @param space 「已用 3.2 MB，上限 100 MB」
     * @param spacePercent how much of the trip's space is used, 0–100
     * @param nearlyFull the space is running out
     * @param groups the documents, in the order they are needed
     */
    public record Board(int count, String space, int spacePercent, boolean nearlyFull, List<Group> groups) { }

    /**
     * The documents needed at one stop, on one day, or before the trip.
     *
     * @param key names the group in the markup: before, day-2, stop-{id}
     * @param when 「04/10 週五」; null before the trip
     * @param title the stop's name, 「第 2 天」 or 「出發前」
     */
    public record Group(String key, String when, String title, List<Row> rows) { }

    /**
     * A document in the list.
     *
     * @param sub 「PDF　1.2 MB　小明上傳」
     * @param fresh it was uploaded just now
     */
    public record Row(UUID id, String title, String sub, String icon, String href, boolean fresh) { }

    /**
     * A document's details, in the sheet.
     *
     * @param kind 「PDF」「圖片」「檔案」
     * @param fileName the name the file had when it was uploaded
     * @param place where it is needed: 「出發前」, 「第 2 天（04/11 週六）」, 「淺草寺（04/10 週五）」
     * @param uploaded 「小明，2026/11/22」
     * @param preview how the page can show it: image, pdf or none
     * @param fileHref where the file itself is
     */
    public record Detail(UUID id, String title, String kind, String fileName, String size, String category,
                         String icon, String place, String uploaded, String preview, String fileHref) { }

    /** One choice of where a document is needed. */
    public record Place(String value, String label) { }

    /** The choices of one day: the day itself and its stops. */
    public record PlaceDay(String label, List<Place> places) { }

    /**
     * One trip's documents on the page across trips.
     *
     * @param tripId the trip
     * @param title the trip's name
     * @param href the trip's document page
     * @param count 「12 份」: how many the trip has; 「3 份符合」 while searching
     * @param rows the latest few, newest first; while searching, the ones that match
     * @param more 「看全部 12 份」 when the trip has more than the rows show, else null
     */
    public record Shelf(UUID tripId, String title, String href, String count, List<Row> rows, String more) { }

    /**
     * The document page across trips.
     *
     * @param total how many documents the reader's trips hold
     * @param summary 「23 份文件，共 12.4 MB」
     * @param query what is being searched for, or null
     * @param found how many documents match the search; the total without one
     * @param shelves the trips that have documents (while searching: that have a match),
     *                the one with the newest document first
     */
    public record Library(long total, String summary, String query, int found, List<Shelf> shelves) { }

    /** Where the upload form says a document is needed. */
    public record Where(Integer day, UUID stopId) {
        public static final Where BEFORE_THE_TRIP = new Where(null, null);
    }

    /**
     * @contract
     *   - pre: trip != null; documents and stops may be null (taken as none)
     *   - post: the documents that belong to no day come first, then day by day; within a
     *           day the ones for the whole day, then stop by stop in the order of the route
     *   - post: a document whose stop is gone is listed under its day when it has one,
     *           otherwise before the trip
     *
     * @param tripBase where the trip's pages start: /trips/{id} or /demo/trip
     * @param fresh the document that was uploaded just now, or null
     * @param today the reader's day (dates of another year are written with the year)
     */
    public Board board(TripResponse trip, List<DocumentResponse> documents, List<ActivityResponse> stops,
                       String tripBase, UUID fresh, LocalDate today) {
        List<DocumentResponse> all = documents != null ? documents : List.of();
        Map<UUID, ActivityResponse> stopById = byId(stops);

        Map<String, Group> groups = new LinkedHashMap<>();
        Map<String, long[]> order = new LinkedHashMap<>();
        for (DocumentResponse doc : all) {
            ActivityResponse stop = doc.getRelatedActivityId() != null ? stopById.get(doc.getRelatedActivityId()) : null;
            Integer day = stop != null ? Integer.valueOf(stop.getDay()) : validDay(doc.getRelatedDay());
            String key;
            String title;
            long[] position;
            if (stop != null) {
                key = "stop-" + stop.getId();
                title = RouteText.nameOf(stop);
                position = new long[] {day, 1, stop.getSortOrder()};
            } else if (day != null) {
                key = "day-" + day;
                title = "第 " + day + " 天";
                position = new long[] {day, 0, 0};
            } else {
                key = "before";
                title = BEFORE;
                position = new long[] {0, 0, 0};
            }
            String when = day != null ? dateOf(trip, day, today) : null;
            groups.computeIfAbsent(key, k -> new Group(k, when, title, new ArrayList<>()))
                    .rows().add(row(doc, tripBase, fresh));
            order.putIfAbsent(key, position);
        }

        List<Group> sorted = groups.values().stream()
                .sorted(Comparator.<Group>comparingLong(group -> order.get(group.key())[0])
                        .thenComparingLong(group -> order.get(group.key())[1])
                        .thenComparingLong(group -> order.get(group.key())[2]))
                .toList();

        long used = all.stream().mapToLong(DocumentResponse::getFileSize).sum();
        int percent = (int) Math.min(100, Math.round(used * 100.0 / Document.MAX_TRIP_STORAGE));
        if (used > 0 && percent == 0) {
            percent = 1;
        }
        String space = "已用 " + sizeOf(used) + "，上限 " + sizeOf(Document.MAX_TRIP_STORAGE);
        return new Board(all.size(), space, percent, percent >= NEARLY_FULL_PERCENT, sorted);
    }

    /**
     * The documents of all the reader's trips, trip by trip.
     *
     * @contract
     *   - pre: documents are newest first; documents and trips may be null (taken as none)
     *   - post: without a query a shelf shows at most {@link #SHELF_SIZE} rows and says
     *           how many the trip has; a trip of `trips` none of whose documents were
     *           given still gets its shelf, with the link to all of them
     *   - post: with a query only trips with a match are listed, with every match
     *   - post: a row leads to the document on its trip's document page
     *
     * @param documents the documents to show (the matches, when searching)
     * @param trips the reader's trips that have documents, with how many each has
     * @param total how many documents the reader's trips hold
     * @param bytes how much space they take
     * @param query what is being searched for; blank counts as none
     */
    public Library library(List<DocumentWithTripResponse> documents, List<TripSummary> trips, long total, long bytes,
                           String query) {
        List<DocumentWithTripResponse> all = documents != null ? documents : List.of();
        String asked = query != null && !query.isBlank() ? query.strip() : null;

        Map<UUID, Long> held = new LinkedHashMap<>();
        Map<UUID, String> names = new LinkedHashMap<>();
        for (TripSummary trip : trips != null ? trips : List.<TripSummary>of()) {
            held.put(trip.getId(), trip.getDocumentCount());
            names.put(trip.getId(), trip.getTitle());
        }

        Map<UUID, List<Row>> rows = new LinkedHashMap<>();
        for (DocumentWithTripResponse doc : all) {
            names.putIfAbsent(doc.getTripId(), doc.getTripTitle());
            rows.computeIfAbsent(doc.getTripId(), id -> new ArrayList<>()).add(new Row(
                    doc.getId(),
                    titleOf(doc.getDescription(), doc.getOriginalFileName()),
                    subOf(doc.getMimeType(), doc.getFileSize(), doc.getUploadedByName()),
                    iconOf(doc.getCategory()),
                    "/trips/" + doc.getTripId() + "/documents/" + doc.getId(),
                    false));
        }
        if (asked == null) {
            held.keySet().forEach(id -> rows.computeIfAbsent(id, missing -> new ArrayList<>()));
        }

        List<Shelf> shelves = new ArrayList<>();
        rows.forEach((tripId, found) -> {
            long count = Math.max(held.getOrDefault(tripId, 0L), found.size());
            String href = "/trips/" + tripId + "/documents";
            if (asked != null) {
                shelves.add(new Shelf(tripId, names.get(tripId), href, found.size() + " 份符合", found, null));
                return;
            }
            List<Row> shown = found.size() > SHELF_SIZE ? List.copyOf(found.subList(0, SHELF_SIZE)) : found;
            shelves.add(new Shelf(tripId, names.get(tripId), href, count + " 份", shown,
                    count > shown.size() ? "看全部 " + count + " 份" : null));
        });

        String summary = total + " 份文件，共 " + sizeOf(bytes);
        return new Library(total, summary, asked, asked != null ? all.size() : (int) Math.min(total, Integer.MAX_VALUE),
                shelves);
    }

    /**
     * @contract
     *   - pre: doc != null, fileHref != null
     *   - post: preview is image for JPEG and PNG, pdf for PDF, none for anything else
     *           (a browser other than Safari cannot show HEIC)
     *
     * @param stops the trip's stops, to say where the document is needed
     * @param fileHref where the file itself is
     * @param zone the reader's time zone, for the day it was uploaded
     */
    public Detail detail(TripResponse trip, DocumentResponse doc, List<ActivityResponse> stops,
                         String fileHref, LocalDate today, ZoneId zone) {
        ActivityResponse stop = doc.getRelatedActivityId() != null ? byId(stops).get(doc.getRelatedActivityId()) : null;
        Integer day = stop != null ? Integer.valueOf(stop.getDay()) : validDay(doc.getRelatedDay());
        String place;
        if (stop != null) {
            place = RouteText.nameOf(stop) + "（" + dateOf(trip, day, today) + "）";
        } else if (day != null) {
            place = "第 " + day + " 天（" + dateOf(trip, day, today) + "）";
        } else {
            place = BEFORE;
        }

        String who = doc.getUploadedByName() != null && !doc.getUploadedByName().isBlank() ? doc.getUploadedByName() : null;
        String day0 = doc.getCreatedAt() != null ? UPLOADED.format(doc.getCreatedAt().atZone(zone)) : null;
        String uploaded = who != null && day0 != null ? who + "，" + day0 : who != null ? who : day0;

        String mime = doc.getMimeType() != null ? doc.getMimeType().toLowerCase() : "";
        String preview = SHOWN_AS_IMAGE.contains(mime) ? "image" : "application/pdf".equals(mime) ? "pdf" : "none";

        return new Detail(doc.getId(), titleOf(doc), kindOf(doc), doc.getOriginalFileName(), sizeOf(doc.getFileSize()),
                categoryLabel(doc.getCategory()), iconOf(doc.getCategory()), place, uploaded, preview, fileHref);
    }

    /**
     * The choices of 「什麼時候用」 in the upload form: each day of the trip, and under it the
     * day's stops.
     *
     * @contract
     *   - post: one entry per day of the trip, in order; the first choice of a day is the
     *           day itself (value 「day:2」), then its stops in the order of the route
     *           (value 「stop:{id}」, label 「10:00　淺草寺」)
     *   - post: empty for a trip without dates
     */
    public List<PlaceDay> places(TripResponse trip, List<ActivityResponse> stops, LocalDate today) {
        int days = daysOf(trip);
        List<ActivityResponse> all = stops != null ? stops : List.of();
        List<PlaceDay> result = new ArrayList<>();
        for (int day = 1; day <= days; day++) {
            int number = day;
            List<Place> places = new ArrayList<>();
            places.add(new Place("day:" + day, "這一天，不指定哪一站"));
            all.stream()
                    .filter(stop -> stop.getDay() == number)
                    .sorted(Comparator.comparingInt(ActivityResponse::getSortOrder))
                    .forEach(stop -> places.add(new Place("stop:" + stop.getId(),
                            (stop.getStartTime() != null ? TIME.format(stop.getStartTime()) + "　" : "") + RouteText.nameOf(stop))));
            result.add(new PlaceDay("第 " + day + " 天　" + dateOf(trip, day, today), places));
        }
        return result;
    }

    /**
     * Reads what the upload form sent for 「什麼時候用」.
     *
     * @contract
     *   - post: 「stop:{id}」 of one of the trip's stops → that stop; 「day:n」 of one of the
     *           trip's days → that day; anything else (nothing, a stop that is gone, a
     *           day the trip does not have) → before the trip
     */
    public Where where(String value, TripResponse trip, List<ActivityResponse> stops) {
        if (value == null || value.isBlank()) {
            return Where.BEFORE_THE_TRIP;
        }
        try {
            if (value.startsWith("stop:")) {
                UUID id = UUID.fromString(value.substring(5));
                return byId(stops).containsKey(id) ? new Where(null, id) : Where.BEFORE_THE_TRIP;
            }
            if (value.startsWith("day:")) {
                int day = Integer.parseInt(value.substring(4));
                return day >= 1 && day <= daysOf(trip) ? new Where(day, null) : Where.BEFORE_THE_TRIP;
            }
        } catch (IllegalArgumentException e) {
            // Not a stop or a day: taken as nothing chosen
        }
        return Where.BEFORE_THE_TRIP;
    }

    /** What a document is called: the name it was given, otherwise the file's name. */
    public static String titleOf(DocumentResponse doc) {
        return titleOf(doc.getDescription(), doc.getOriginalFileName());
    }

    private static String titleOf(String given, String file) {
        if (given != null && !given.isBlank()) {
            return given.strip();
        }
        return file != null && !file.isBlank() ? file : "沒有名稱的檔案";
    }

    /** 「PDF」「圖片」「檔案」. */
    public static String kindOf(DocumentResponse doc) {
        return kindOf(doc.getMimeType());
    }

    private static String kindOf(String mimeType) {
        String mime = mimeType != null ? mimeType.toLowerCase() : "";
        return "application/pdf".equals(mime) ? "PDF" : mime.startsWith("image/") ? "圖片" : "檔案";
    }

    /** 「PDF　1.2 MB　小美上傳」 */
    private static String subOf(String mimeType, long bytes, String uploader) {
        StringBuilder sub = new StringBuilder(kindOf(mimeType)).append("　").append(sizeOf(bytes));
        if (uploader != null && !uploader.isBlank()) {
            sub.append("　").append(uploader).append("上傳");
        }
        return sub.toString();
    }

    /** The icon of a document's category: tickets, receipts, reservations; anything else is a file. */
    public static String iconOf(String category) {
        return switch (category != null ? category : "") {
            case "tickets" -> "ticket";
            case "receipts" -> "receipt";
            case "reservations" -> "bed";
            default -> "file";
        };
    }

    /** 「票券」「收據」「訂位」「其他」. */
    public static String categoryLabel(String category) {
        return switch (category != null ? category : "") {
            case "tickets" -> "票券";
            case "receipts" -> "收據";
            case "reservations" -> "訂位";
            default -> "其他";
        };
    }

    /** The category the form sent, or 「other」 when it is none of the four. */
    public static String categoryOf(String value) {
        return value != null && Set.of("tickets", "receipts", "reservations").contains(value) ? value : "other";
    }

    /** 「820 B」「340 KB」「1.2 MB」. */
    public static String sizeOf(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return Math.round(bytes / 1024.0) + " KB";
        }
        BigDecimal mb = BigDecimal.valueOf(bytes).divide(BigDecimal.valueOf(1024 * 1024), 1, RoundingMode.HALF_UP);
        return mb.stripTrailingZeros().toPlainString() + " MB";
    }

    private Row row(DocumentResponse doc, String tripBase, UUID fresh) {
        return new Row(doc.getId(), titleOf(doc), subOf(doc.getMimeType(), doc.getFileSize(), doc.getUploadedByName()),
                iconOf(doc.getCategory()),
                tripBase + "/documents/" + doc.getId(), doc.getId() != null && doc.getId().equals(fresh));
    }

    private static Map<UUID, ActivityResponse> byId(List<ActivityResponse> stops) {
        if (stops == null) {
            return Map.of();
        }
        return stops.stream()
                .filter(stop -> stop.getId() != null)
                .collect(Collectors.toMap(ActivityResponse::getId, Function.identity(), (first, second) -> first));
    }

    private static Integer validDay(Integer day) {
        return day != null && day >= 1 ? day : null;
    }

    private static int daysOf(TripResponse trip) {
        if (trip.getStartDate() == null || trip.getEndDate() == null || trip.getEndDate().isBefore(trip.getStartDate())) {
            return 0;
        }
        return (int) ChronoUnit.DAYS.between(trip.getStartDate(), trip.getEndDate()) + 1;
    }

    /** 「04/10 週五」 for the trip's n-th day; 「第 n 天」 for a trip without dates. */
    private static String dateOf(TripResponse trip, int day, LocalDate today) {
        if (trip.getStartDate() == null) {
            return "第 " + day + " 天";
        }
        return ExpenseViewHelper.dated(trip.getStartDate().plusDays(day - 1L), today);
    }
}
