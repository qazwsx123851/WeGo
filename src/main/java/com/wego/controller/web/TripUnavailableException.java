package com.wego.controller.web;

import java.util.UUID;

/**
 * The trip of the request cannot be opened by the person asking: there is no such trip,
 * or they may not see it. The two are one answer, so the answer does not tell which
 * trips exist.
 *
 * @contract
 *   - post: WebExceptionHandler answers by sending the person to the trip list, which
 *           says so (BaseWebController.TRIP_NOT_FOUND)
 */
public class TripUnavailableException extends RuntimeException {

    public TripUnavailableException(UUID tripId) {
        super("Trip " + tripId + " cannot be opened");
    }
}
