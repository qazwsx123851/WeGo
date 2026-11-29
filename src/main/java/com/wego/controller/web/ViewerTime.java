package com.wego.controller.web;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * What day and time it is for the person looking at a page.
 *
 * A trip only stores its first and last day, so "has it started?" depends on where the
 * reader is. The browser reports its time zone in a cookie (set by the bundled script,
 * src/main/frontend/src/js/lib/timezone.js); the server uses it to decide what "today" is.
 * Without the cookie — the very first request, or a browser without JavaScript — the
 * product's home time zone is used.
 *
 * Controllers read the time here and pass it on; services do not see the request.
 *
 * @contract
 *   - calledBy: web controllers that show something relative to today
 */
@Component
public class ViewerTime {

    /** Name of the cookie holding the browser's IANA time zone, for example "Asia/Tokyo". */
    public static final String COOKIE = "wego_tz";

    /** Used when the browser has not said where it is. */
    static final ZoneId FALLBACK = ZoneId.of("Asia/Taipei");

    private static final int MAX_ZONE_LENGTH = 64;

    private final Clock clock;

    public ViewerTime() {
        this(Clock.systemUTC());
    }

    ViewerTime(Clock clock) {
        this.clock = clock;
    }

    /**
     * The reader's time zone.
     *
     * @contract
     *   - pre: request != null
     *   - post: never null
     *   - post: the fallback zone when the cookie is missing or is not a time zone; the
     *           cookie's value is never used for anything but naming a zone
     *
     * @param request the current request
     * @return the zone to tell the time in
     */
    public ZoneId zone(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return FALLBACK;
        }
        for (Cookie cookie : cookies) {
            if (!COOKIE.equals(cookie.getName())) {
                continue;
            }
            String value = cookie.getValue();
            if (value == null || value.isBlank() || value.length() > MAX_ZONE_LENGTH) {
                return FALLBACK;
            }
            try {
                return ZoneId.of(value);
            } catch (DateTimeException e) {
                return FALLBACK;
            }
        }
        return FALLBACK;
    }

    /**
     * The date it is for the reader.
     *
     * @contract
     *   - pre: request != null
     *   - calls: {@link #zone(HttpServletRequest)}
     *
     * @param request the current request
     * @return today in the reader's zone
     */
    public LocalDate today(HttpServletRequest request) {
        return LocalDate.now(clock.withZone(zone(request)));
    }

    /**
     * The date and time it is for the reader.
     *
     * @contract
     *   - pre: request != null
     *   - calls: {@link #zone(HttpServletRequest)}
     *
     * @param request the current request
     * @return now in the reader's zone
     */
    public LocalDateTime now(HttpServletRequest request) {
        return LocalDateTime.now(clock.withZone(zone(request)));
    }
}
