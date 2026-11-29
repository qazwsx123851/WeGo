package com.wego.dto.request;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.entity.TransportMode;
import com.wego.entity.TransportSource;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;
import java.util.UUID;

/**
 * The form that adds or edits a stop of the route (templates/activity/fragments.html,
 * `form`).
 *
 * The field names are the ones the form has always posted (placeName, activityDate,
 * notes …), so a form sent without JavaScript and the tests' helpers keep working.
 *
 * @contract
 *   - invariant: a message says what to do, in the page's language; it is shown under the
 *                field it belongs to
 *   - calledBy: ActivityWebController
 */
@Data
public class StopForm {

    /** The kinds of stop the form offers. They become the place's category (PlaceService). */
    public static final String ATTRACTION = "ATTRACTION";
    public static final String RESTAURANT = "RESTAURANT";
    public static final String TRANSPORT = "TRANSPORT";
    public static final String ACCOMMODATION = "ACCOMMODATION";

    @NotBlank(message = "寫下要去的地方，例如「淺草寺」。")
    @Size(max = 200, message = "地點名稱最多 200 個字，請寫短一點。")
    private String placeName;

    @Size(max = 500, message = "地址最多 500 個字，請寫短一點。")
    private String address;

    /** The place's id at Google, when it was picked from the search results. */
    @Size(max = 100)
    private String placeId;

    private Double latitude;

    private Double longitude;

    private String type = ATTRACTION;

    @NotNull(message = "選這一站排在哪一天。")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate activityDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.TIME)
    private LocalTime startTime;

    @Min(value = 0, message = "停留時間請填 0 到 1440 分鐘。")
    @Max(value = 1440, message = "停留時間請填 0 到 1440 分鐘。")
    private Integer durationMinutes;

    @Size(max = 1000, message = "備註最多 1000 個字，請寫短一點。")
    private String notes;

    @NotNull(message = "選怎麼到這一站。")
    private TransportMode transportMode = TransportMode.WALKING;

    @Min(value = 0, message = "交通時間請填 0 到 2880 分鐘。")
    @Max(value = 2880, message = "交通時間請填 0 到 2880 分鐘。")
    private Integer manualTransportMinutes;

    /**
     * An empty form for a day.
     *
     * @param date the day the stop goes to, may be null
     * @return the form
     */
    public static StopForm forDay(LocalDate date) {
        StopForm form = new StopForm();
        form.setActivityDate(date);
        return form;
    }

    /**
     * The form holding a stop as it is, to edit it or to add another like it.
     *
     * @contract
     *   - post: manualTransportMinutes is set only when the stop's time was typed by hand
     *   - post: a stop without a way of travelling gets the form's default (WALKING)
     *
     * @param stop the stop
     * @param date the stop's date
     * @return the form
     */
    public static StopForm from(ActivityResponse stop, LocalDate date) {
        StopForm form = forDay(date);
        PlaceResponse place = stop.getPlace();
        if (place != null) {
            form.setPlaceName(place.getName());
            form.setAddress(place.getAddress());
            form.setPlaceId(place.getGooglePlaceId());
            if (place.getLatitude() != 0 || place.getLongitude() != 0) {
                form.setLatitude(place.getLatitude());
                form.setLongitude(place.getLongitude());
            }
            form.setType(typeOf(place.getCategory()));
        }
        form.setStartTime(stop.getStartTime());
        form.setDurationMinutes(stop.getDurationMinutes());
        form.setNotes(stop.getNote());
        if (stop.getTransportMode() != null) {
            form.setTransportMode(stop.getTransportMode());
        }
        if (stop.getTransportSource() == TransportSource.MANUAL) {
            form.setManualTransportMinutes(stop.getTransportDurationMinutes());
        }
        return form;
    }

    /**
     * The form's kind of stop for a place's category.
     *
     * @contract
     *   - post: one of the four kinds; a category the form has no kind for is an attraction
     *
     * @param category the place's category, may be null
     * @return the kind
     */
    public static String typeOf(String category) {
        if (category == null) {
            return ATTRACTION;
        }
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "restaurant", "cafe", "bakery", "bar", "food", "meal_takeaway" -> RESTAURANT;
            case "lodging", "hotel" -> ACCOMMODATION;
            case "airport", "transit_station", "train_station", "subway_station", "bus_station" -> TRANSPORT;
            default -> ATTRACTION;
        };
    }

    /**
     * @contract
     *   - post: true when the way of travelling has no route to look up (a flight, the
     *           high-speed rail) and no time was typed
     *
     * @return whether the time of the journey is missing
     */
    public boolean lacksManualTime() {
        return transportMode != null && transportMode.requiresManualInput()
                && (manualTransportMinutes == null || manualTransportMinutes <= 0);
    }

    /**
     * @param place the stop's place
     * @param day the trip's day the stop goes to, 1-based
     * @return the request that adds the stop
     */
    public CreateActivityRequest toCreateRequest(UUID place, int day) {
        return CreateActivityRequest.builder()
                .placeId(place)
                .day(day)
                .startTime(startTime)
                .durationMinutes(durationMinutes)
                .note(blankToNull(notes))
                .transportMode(transportMode)
                .manualTransportMinutes(manualMinutes())
                .build();
    }

    /**
     * @contract
     *   - post: a time or a duration left empty is cleared, and so is an empty note
     *
     * @param place the stop's place
     * @param day the trip's day the stop goes to, 1-based
     * @return the request that saves the stop
     */
    public UpdateActivityRequest toUpdateRequest(UUID place, int day) {
        return UpdateActivityRequest.builder()
                .placeId(place)
                .day(day)
                .startTime(startTime)
                .clearStartTime(startTime == null)
                .durationMinutes(durationMinutes)
                .clearDuration(durationMinutes == null)
                .note(notes == null ? "" : notes.trim())
                .transportMode(transportMode)
                .manualTransportMinutes(manualMinutes())
                .build();
    }

    private Integer manualMinutes() {
        return manualTransportMinutes != null && manualTransportMinutes > 0 ? manualTransportMinutes : null;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
