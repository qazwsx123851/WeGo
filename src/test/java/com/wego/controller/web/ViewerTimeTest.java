package com.wego.controller.web;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ViewerTime")
class ViewerTimeTest {

    // 2026-04-10 16:30 UTC: already the 11th in Taipei and Tokyo, still the 10th in Los Angeles
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-04-10T16:30:00Z"), ZoneOffset.UTC);

    private final ViewerTime viewerTime = new ViewerTime(CLOCK);

    private static MockHttpServletRequest requestWithZone(String zone) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(ViewerTime.COOKIE, zone));
        return request;
    }

    @Test
    @DisplayName("uses the time zone the browser reported")
    void zone_withCookie_shouldUseIt() {
        assertThat(viewerTime.zone(requestWithZone("America/Los_Angeles"))).isEqualTo(ZoneId.of("America/Los_Angeles"));
    }

    @Test
    @DisplayName("today depends on where the reader is")
    void today_shouldFollowTheReadersZone() {
        assertThat(viewerTime.today(requestWithZone("America/Los_Angeles"))).isEqualTo(LocalDate.of(2026, 4, 10));
        assertThat(viewerTime.today(requestWithZone("Asia/Tokyo"))).isEqualTo(LocalDate.of(2026, 4, 11));
    }

    @Test
    @DisplayName("now is the reader's local time")
    void now_shouldFollowTheReadersZone() {
        assertThat(viewerTime.now(requestWithZone("Asia/Tokyo"))).isEqualTo(LocalDateTime.of(2026, 4, 11, 1, 30));
    }

    @Test
    @DisplayName("without the cookie it is Taipei time")
    void zone_withoutCookie_shouldFallBack() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(viewerTime.zone(request)).isEqualTo(ViewerTime.FALLBACK);
        assertThat(viewerTime.today(request)).isEqualTo(LocalDate.of(2026, 4, 11));
    }

    @Test
    @DisplayName("other cookies are ignored")
    void zone_withOtherCookies_shouldFallBack() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("JSESSIONID", "abc"));

        assertThat(viewerTime.zone(request)).isEqualTo(ViewerTime.FALLBACK);
    }

    @Test
    @DisplayName("a value that is not a time zone falls back")
    void zone_withGarbage_shouldFallBack() {
        assertThat(viewerTime.zone(requestWithZone("Not/AZone"))).isEqualTo(ViewerTime.FALLBACK);
        assertThat(viewerTime.zone(requestWithZone("<script>"))).isEqualTo(ViewerTime.FALLBACK);
        assertThat(viewerTime.zone(requestWithZone(""))).isEqualTo(ViewerTime.FALLBACK);
        assertThat(viewerTime.zone(requestWithZone("A".repeat(200)))).isEqualTo(ViewerTime.FALLBACK);
    }
}
