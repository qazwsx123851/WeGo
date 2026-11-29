package com.wego.service;

import com.wego.dto.response.ActivityResponse;
import com.wego.entity.TransportSource;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * How the pages word a stop and the way to it: 「停留 90 分」「步行 6 分，450 m」.
 *
 * One place, so the overview and the route page say the same thing about the same stop.
 *
 * @contract
 *   - calledBy: TripOverviewViewHelper, RouteViewHelper
 */
public final class RouteText {

    /** What a stop is called while its place has no name. */
    public static final String UNNAMED = "還沒命名的地點";

    private static final int METERS_PER_KM = 1000;

    private RouteText() {}

    /**
     * The way to a stop, in words.
     *
     * @param icon the icon of the way of travelling
     * @param text 「步行 6 分，450 m」
     * @param estimated true when the time comes from the straight-line distance, not from a
     *                  route
     */
    public record Leg(String icon, String text, boolean estimated) {}

    /**
     * The way to a stop from the one before it. The route keeps it with the stop one
     * arrives at.
     *
     * @contract
     *   - post: null when there is nothing to say: no way of travelling, one that is not
     *           worked out, or no duration
     *   - post: the distance is left out when it is not known; under a kilometre it is in
     *           metres, from there in kilometres with at most one decimal
     *
     * @param to the stop one arrives at
     * @return the leg, or null
     */
    public static Leg legTo(ActivityResponse to) {
        CategoryLook look = CategoryLook.ofTransport(to.getTransportMode());
        if (look == null || to.getTransportDurationMinutes() == null) {
            return null;
        }
        StringBuilder text = new StringBuilder(look.label())
                .append(' ').append(to.getTransportDurationMinutes()).append(" 分");
        Integer meters = to.getTransportDistanceMeters();
        if (meters != null && meters > 0) {
            text.append('，').append(distance(meters));
        }
        return new Leg(look.icon(), text.toString(), to.getTransportSource() == TransportSource.HAVERSINE);
    }

    /**
     * @contract
     *   - post: 「450 m」 under a kilometre, else 「1.2 km」「65.5 km」「2 km」
     *
     * @param meters a distance
     * @return the distance as text
     */
    public static String distance(int meters) {
        if (meters < METERS_PER_KM) {
            return meters + " m";
        }
        BigDecimal km = BigDecimal.valueOf(meters).divide(BigDecimal.valueOf(METERS_PER_KM), 1, RoundingMode.HALF_UP);
        return km.stripTrailingZeros().toPlainString() + " km";
    }

    /**
     * @contract
     *   - post: the place's name, or {@link #UNNAMED} when there is none
     *
     * @param stop a stop
     * @return what to call it
     */
    public static String nameOf(ActivityResponse stop) {
        String name = stop.getPlace() != null ? stop.getPlace().getName() : null;
        return name == null || name.isBlank() ? UNNAMED : name;
    }

    /**
     * @contract
     *   - post: 「停留 90 分」, or null without a duration
     *
     * @param minutes how long one stays, may be null
     * @return the stay as text, or null
     */
    public static String stay(Integer minutes) {
        return minutes != null && minutes > 0 ? "停留 " + minutes + " 分" : null;
    }
}
