package com.wego.dto.request;

import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.entity.TransportMode;
import com.wego.entity.TransportSource;
import com.wego.service.PlaceService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("StopForm")
class StopFormTest {

    private static final LocalDate DATE = LocalDate.of(2026, 4, 11);
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private StopForm filled() {
        StopForm form = StopForm.forDay(DATE);
        form.setPlaceName("淺草寺");
        return form;
    }

    @Test
    @DisplayName("a new form: the day given, an attraction, on foot")
    void forDay() {
        StopForm form = StopForm.forDay(DATE);

        assertThat(form.getActivityDate()).isEqualTo(DATE);
        assertThat(form.getType()).isEqualTo(StopForm.ATTRACTION);
        assertThat(form.getTransportMode()).isEqualTo(TransportMode.WALKING);
        assertThat(form.getPlaceName()).isNull();
    }

    @Test
    @DisplayName("from a stop: everything the stop has; the travel time only when it was typed by hand")
    void from() {
        ActivityResponse stop = ActivityResponse.builder()
                .place(PlaceResponse.builder().name("成田機場").address("千葉縣成田市").googlePlaceId("ChIJnarita")
                        .latitude(35.772).longitude(140.3929).category("airport").build())
                .startTime(LocalTime.of(14, 5)).durationMinutes(120).note("第二航廈")
                .transportMode(TransportMode.FLIGHT).transportDurationMinutes(210)
                .transportSource(TransportSource.MANUAL).build();

        StopForm form = StopForm.from(stop, DATE);

        assertThat(form.getPlaceName()).isEqualTo("成田機場");
        assertThat(form.getAddress()).isEqualTo("千葉縣成田市");
        assertThat(form.getPlaceId()).isEqualTo("ChIJnarita");
        assertThat(form.getLatitude()).isEqualTo(35.772);
        assertThat(form.getLongitude()).isEqualTo(140.3929);
        assertThat(form.getType()).isEqualTo(StopForm.TRANSPORT);
        assertThat(form.getActivityDate()).isEqualTo(DATE);
        assertThat(form.getStartTime()).isEqualTo(LocalTime.of(14, 5));
        assertThat(form.getDurationMinutes()).isEqualTo(120);
        assertThat(form.getNotes()).isEqualTo("第二航廈");
        assertThat(form.getTransportMode()).isEqualTo(TransportMode.FLIGHT);
        assertThat(form.getManualTransportMinutes()).isEqualTo(210);

        stop.setTransportSource(TransportSource.GOOGLE_API);
        assertThat(StopForm.from(stop, DATE).getManualTransportMinutes()).isNull();
    }

    @Test
    @DisplayName("from a stop typed by hand: no position (0, 0 is none), and the form's defaults where the stop has nothing")
    void from_bare() {
        ActivityResponse stop = ActivityResponse.builder()
                .place(PlaceResponse.builder().name("巷口的麵店").build()).build();

        StopForm form = StopForm.from(stop, DATE);

        assertThat(form.getLatitude()).isNull();
        assertThat(form.getLongitude()).isNull();
        assertThat(form.getType()).isEqualTo(StopForm.ATTRACTION);
        assertThat(form.getTransportMode()).isEqualTo(TransportMode.WALKING);

        assertThat(StopForm.from(ActivityResponse.builder().build(), DATE).getPlaceName()).isNull();
    }

    @Test
    @DisplayName("typeOf: the form's four kinds from a place's category, whatever its case")
    void typeOf() {
        assertThat(StopForm.typeOf("restaurant")).isEqualTo(StopForm.RESTAURANT);
        assertThat(StopForm.typeOf("RESTAURANT")).isEqualTo(StopForm.RESTAURANT);
        assertThat(StopForm.typeOf("cafe")).isEqualTo(StopForm.RESTAURANT);
        assertThat(StopForm.typeOf("lodging")).isEqualTo(StopForm.ACCOMMODATION);
        assertThat(StopForm.typeOf("train_station")).isEqualTo(StopForm.TRANSPORT);
        assertThat(StopForm.typeOf("airport")).isEqualTo(StopForm.TRANSPORT);
        assertThat(StopForm.typeOf("museum")).isEqualTo(StopForm.ATTRACTION);
        assertThat(StopForm.typeOf(null)).isEqualTo(StopForm.ATTRACTION);
    }

    @Test
    @DisplayName("typeOf: a kind saved with a place comes back as the same kind when the stop is edited")
    void typeOf_roundTrip() {
        for (String kind : new String[] {StopForm.ATTRACTION, StopForm.RESTAURANT, StopForm.TRANSPORT, StopForm.ACCOMMODATION}) {
            assertThat(StopForm.typeOf(PlaceService.mapTypeToCategory(kind))).as(kind).isEqualTo(kind);
        }
    }

    @Test
    @DisplayName("a flight or the high-speed rail needs a time typed in; the others do not")
    void lacksManualTime() {
        StopForm form = filled();
        assertThat(form.lacksManualTime()).isFalse();

        form.setTransportMode(TransportMode.FLIGHT);
        assertThat(form.lacksManualTime()).isTrue();
        form.setManualTransportMinutes(0);
        assertThat(form.lacksManualTime()).isTrue();
        form.setManualTransportMinutes(210);
        assertThat(form.lacksManualTime()).isFalse();

        form.setTransportMode(TransportMode.HIGH_SPEED_RAIL);
        form.setManualTransportMinutes(null);
        assertThat(form.lacksManualTime()).isTrue();
    }

    @Test
    @DisplayName("toCreateRequest: the fields as typed; an empty note is no note")
    void toCreateRequest() {
        UUID place = UUID.randomUUID();
        StopForm form = filled();
        form.setStartTime(LocalTime.of(9, 30));
        form.setDurationMinutes(90);
        form.setNotes("  帶零錢  ");
        form.setTransportMode(TransportMode.TRANSIT);
        form.setManualTransportMinutes(0);

        CreateActivityRequest request = form.toCreateRequest(place, 2);

        assertThat(request.getPlaceId()).isEqualTo(place);
        assertThat(request.getDay()).isEqualTo(2);
        assertThat(request.getStartTime()).isEqualTo(LocalTime.of(9, 30));
        assertThat(request.getDurationMinutes()).isEqualTo(90);
        assertThat(request.getNote()).isEqualTo("帶零錢");
        assertThat(request.getTransportMode()).isEqualTo(TransportMode.TRANSIT);
        assertThat(request.getManualTransportMinutes()).isNull();

        form.setNotes("   ");
        assertThat(form.toCreateRequest(place, 2).getNote()).isNull();
    }

    @Test
    @DisplayName("toUpdateRequest: what was left empty is cleared, what was filled in is kept")
    void toUpdateRequest() {
        UUID place = UUID.randomUUID();
        StopForm form = filled();

        UpdateActivityRequest emptied = form.toUpdateRequest(place, 3);
        assertThat(emptied.getDay()).isEqualTo(3);
        assertThat(emptied.isClearStartTime()).isTrue();
        assertThat(emptied.isClearDuration()).isTrue();
        assertThat(emptied.getNote()).isEmpty();

        form.setStartTime(LocalTime.of(10, 0));
        form.setDurationMinutes(60);
        form.setNotes(" 早點到 ");
        form.setManualTransportMinutes(45);
        UpdateActivityRequest kept = form.toUpdateRequest(place, 3);
        assertThat(kept.getStartTime()).isEqualTo(LocalTime.of(10, 0));
        assertThat(kept.isClearStartTime()).isFalse();
        assertThat(kept.getDurationMinutes()).isEqualTo(60);
        assertThat(kept.isClearDuration()).isFalse();
        assertThat(kept.getNote()).isEqualTo("早點到");
        assertThat(kept.getManualTransportMinutes()).isEqualTo(45);
    }

    @Test
    @DisplayName("validation: each message says what to do")
    void validation() {
        assertThat(validator.validate(filled())).isEmpty();

        StopForm form = new StopForm();
        form.setPlaceName(" ");
        form.setDurationMinutes(1441);
        form.setManualTransportMinutes(-1);
        form.setNotes("字".repeat(1001));
        form.setTransportMode(null);

        Set<ConstraintViolation<StopForm>> violations = validator.validate(form);

        assertThat(violations).extracting(ConstraintViolation::getMessage).containsExactlyInAnyOrder(
                "寫下要去的地方，例如「淺草寺」。",
                "選這一站排在哪一天。",
                "停留時間請填 0 到 1440 分鐘。",
                "交通時間請填 0 到 2880 分鐘。",
                "備註最多 1000 個字，請寫短一點。",
                "選怎麼到這一站。");
    }
}
