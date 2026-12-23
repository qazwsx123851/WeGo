package com.wego.service.external;

import com.wego.config.GoogleMapsProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.concurrent.Callable;

/**
 * What every question to Google has in common: the key, the connection, one circuit
 * breaker for all of them, and one way of turning what went wrong into a
 * GoogleMapsException.
 *
 * @contract
 *   - invariant: routes and places share the breaker: when Google stops answering one
 *                kind of question, the other is not asked either until the cooldown ends
 */
@Slf4j
final class GoogleMapsCalls {

    private static final int CIRCUIT_BREAKER_THRESHOLD = 5;
    private static final Duration CIRCUIT_BREAKER_COOLDOWN = Duration.ofMinutes(5);

    final GoogleMapsProperties properties;
    final RestTemplate restTemplate;
    final ObjectMapper objectMapper = new ObjectMapper();

    private final CircuitBreaker breaker = new CircuitBreaker("Google Maps",
            () -> CIRCUIT_BREAKER_THRESHOLD, () -> CIRCUIT_BREAKER_COOLDOWN);

    GoogleMapsCalls(GoogleMapsProperties properties, RestTemplate restTemplate) {
        this.properties = properties;
        this.restTemplate = restTemplate;
    }

    /**
     * The headers of a request to one of the newer APIs (Routes, Places).
     *
     * @param fieldMask the fields of the answer that are asked (and paid) for
     */
    HttpHeaders headers(String fieldMask) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Goog-Api-Key", properties.getApiKey());
        headers.set("X-Goog-FieldMask", fieldMask);
        return headers;
    }

    /**
     * @contract
     *   - throws: GoogleMapsException (API_ERROR) while the circuit breaker is open:
     *             Google is not asked
     */
    void requireOpen() {
        if (!breaker.allows()) {
            throw GoogleMapsException.apiError("Service temporarily unavailable (circuit breaker open)");
        }
    }

    /**
     * @contract
     *   - throws: IllegalArgumentException when value is null or blank
     */
    static void requireText(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " cannot be null or empty");
        }
    }

    /**
     * Asks Google something: tells the circuit breaker how it went, and turns whatever
     * went wrong into a GoogleMapsException.
     *
     * @contract
     *   - pre: what completes the sentence "Failed to …"
     *   - post: the call's answer; the breaker has counted a success
     *   - throws: GoogleMapsException — the call's own (counted by recordAnswer), or
     *             API_ERROR for anything else (counted as a failure)
     */
    <T> T asked(String what, Callable<T> call) {
        try {
            T answer = call.call();
            breaker.succeeded();
            return answer;
        } catch (GoogleMapsException e) {
            recordAnswer(e);
            throw e;
        } catch (RestClientException e) {
            breaker.failed();
            log.error("HTTP error ({}): {}", what, e.getMessage());
            throw GoogleMapsException.apiError("HTTP error: " + e.getMessage());
        } catch (Exception e) {
            breaker.failed();
            log.error("Failed to {}: {}", what, e.getMessage(), e);
            throw GoogleMapsException.apiError("Failed to " + what + ": " + e.getMessage());
        }
    }

    /**
     * @contract
     *   - post: "no route" and "no such place" count as the service working; anything
     *           else counts toward opening the circuit breaker
     */
    private void recordAnswer(GoogleMapsException e) {
        if (e.isNotFound()) {
            breaker.succeeded();
        } else {
            breaker.failed();
        }
    }
}
