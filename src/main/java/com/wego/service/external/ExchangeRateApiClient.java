package com.wego.service.external;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.wego.config.ExchangeRateProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.concurrent.Callable;

/**
 * Real implementation of ExchangeRateClient that calls ExchangeRate-API.
 *
 * Uses the ExchangeRate-API v6 (https://www.exchangerate-api.com/).
 * Free tier: 1,500 requests/month with daily updates.
 *
 * Features:
 * - Circuit breaker pattern for resilience
 * - URL sanitization to prevent API key leakage in logs
 * - Timeout configuration via properties
 *
 * @contract
 *   - pre: ExchangeRateProperties must be configured with valid apiKey
 *   - post: All API calls include API key in request
 *   - throws: ExchangeRateException on API errors or invalid responses
 *
 * @see ExchangeRateClient
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "wego.external-api.exchangerate.enabled",
        havingValue = "true"
)
public class ExchangeRateApiClient implements ExchangeRateClient {

    private static final String BASE_URL = "https://v6.exchangerate-api.com/v6";
    private static final Pattern CURRENCY_CODE_PATTERN = Pattern.compile("^[A-Z]{3}$");
    private static final Pattern API_KEY_IN_URL = Pattern.compile(
            "(https://v6\\.exchangerate-api\\.com/v6/)[^/]+(/.*)?");

    private final ExchangeRateProperties properties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    private final CircuitBreaker breaker;

    // Last successful update time
    private volatile Instant lastUpdateTime = Instant.now();

    /**
     * Creates an ExchangeRateApiClient with the specified properties.
     *
     * @contract
     *   - pre: properties != null
     *   - post: Client is ready to make API calls with configured timeouts
     *
     * @param properties ExchangeRate configuration properties
     * @param restTemplate RestTemplate for HTTP calls (shared, connection-pooled)
     */
    @org.springframework.beans.factory.annotation.Autowired
    public ExchangeRateApiClient(ExchangeRateProperties properties,
                                 @org.springframework.beans.factory.annotation.Qualifier("externalApiRestTemplate") RestTemplate restTemplate) {
        if (properties == null) {
            throw new IllegalArgumentException("ExchangeRateProperties cannot be null");
        }
        this.properties = properties;
        this.restTemplate = restTemplate;
        this.objectMapper = new ObjectMapper();
        this.breaker = new CircuitBreaker("ExchangeRate-API",
                properties::getCircuitBreakerFailureThreshold,
                () -> Duration.ofMinutes(properties.getCircuitBreakerCooldownMinutes()));
        log.info("ExchangeRateApiClient initialized (API key configured: {})", properties.hasApiKey());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public BigDecimal getRate(String fromCurrency, String toCurrency) {
        validateCurrencyCode(fromCurrency);
        validateCurrencyCode(toCurrency);

        // Same currency = 1.0
        if (fromCurrency.equals(toCurrency)) {
            return BigDecimal.ONE;
        }

        checkCircuitBreaker();

        log.debug("Getting rate from {} to {}", fromCurrency, toCurrency);

        // Use pair endpoint: /v6/{apiKey}/pair/{from}/{to}
        String url = String.format("%s/%s/pair/%s/%s",
                BASE_URL, properties.getApiKey(), fromCurrency, toCurrency);

        return asked("get exchange rate", () -> {
            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
            JsonNode root = objectMapper.readTree(response.getBody());

            String result = root.path("result").asString("");
            if (!"success".equals(result)) {
                handleApiError(root);
            }

            BigDecimal rate = new BigDecimal(root.path("conversion_rate").asString(""));
            lastUpdateTime = Instant.ofEpochSecond(root.path("time_last_update_unix").asLong(0));

            log.info("Rate {} -> {}: {}", fromCurrency, toCurrency, rate);
            return rate;
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<String, BigDecimal> getAllRates(String baseCurrency) {
        validateCurrencyCode(baseCurrency);
        checkCircuitBreaker();

        log.debug("Getting all rates for base currency {}", baseCurrency);

        // Use latest endpoint: /v6/{apiKey}/latest/{base}
        String url = String.format("%s/%s/latest/%s",
                BASE_URL, properties.getApiKey(), baseCurrency);

        return asked("get exchange rates", () -> {
            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
            JsonNode root = objectMapper.readTree(response.getBody());

            String result = root.path("result").asString("");
            if (!"success".equals(result)) {
                handleApiError(root);
            }

            Map<String, BigDecimal> rates = new HashMap<>();
            JsonNode conversionRates = root.path("conversion_rates");

            for (Map.Entry<String, JsonNode> entry : conversionRates.properties()) {
                rates.put(entry.getKey(), new BigDecimal(entry.getValue().asString("")));
            }

            lastUpdateTime = Instant.ofEpochSecond(root.path("time_last_update_unix").asLong(0));

            log.info("Retrieved {} rates for base currency {}", rates.size(), baseCurrency);
            return rates;
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Instant getLastUpdateTime() {
        return lastUpdateTime;
    }

    /**
     * Handles API error responses.
     */
    private void handleApiError(JsonNode root) {
        String errorType = root.path("error-type").asString("unknown-error");
        log.error("ExchangeRate API error: {}", errorType);

        switch (errorType) {
            case "invalid-key":
                throw ExchangeRateException.invalidApiKey();
            case "inactive-account":
                throw ExchangeRateException.invalidApiKey();
            case "quota-reached":
                throw ExchangeRateException.rateLimitExceeded();
            case "unsupported-code":
                throw ExchangeRateException.unsupportedCurrency("Unknown");
            case "malformed-request":
                throw ExchangeRateException.apiError("Malformed request");
            default:
                throw ExchangeRateException.apiError("API returned error: " + errorType);
        }
    }

    /**
     * Validates that a currency code matches the ISO 4217 format.
     */
    private void validateCurrencyCode(String currencyCode) {
        if (currencyCode == null || !CURRENCY_CODE_PATTERN.matcher(currencyCode).matches()) {
            throw ExchangeRateException.invalidCurrency(currencyCode);
        }
    }

    /**
     * Asks the rate service something: tells the circuit breaker how it went, and turns
     * whatever went wrong into an ExchangeRateException whose message carries no API key.
     *
     * @contract
     *   - pre: what completes the sentence "Failed to …"
     *   - post: the call's answer; the breaker has counted a success
     *   - throws: ExchangeRateException; every one counts as a failure
     */
    private <T> T asked(String what, Callable<T> call) {
        try {
            T answer = call.call();
            breaker.succeeded();
            return answer;
        } catch (ExchangeRateException e) {
            breaker.failed();
            throw e;
        } catch (RestClientException e) {
            breaker.failed();
            String sanitizedMsg = sanitizeError(e.getMessage());
            log.error("HTTP error ({}): {}", what, sanitizedMsg);
            throw ExchangeRateException.networkError(sanitizedMsg);
        } catch (Exception e) {
            breaker.failed();
            String sanitizedMsg = sanitizeError(e.getMessage());
            log.error("Failed to {}: {}", what, sanitizedMsg);
            throw ExchangeRateException.apiError("Failed to " + what + ": " + sanitizedMsg);
        }
    }

    /**
     * Checks if the circuit breaker is open.
     * Throws an exception if too many recent failures.
     */
    private void checkCircuitBreaker() {
        if (!breaker.allows()) {
            throw ExchangeRateException.serviceUnavailable();
        }
    }

    /**
     * Sanitizes error messages to remove API key if present.
     * Prevents accidental logging of sensitive information.
     */
    private String sanitizeError(String message) {
        if (message == null) {
            return "null";
        }
        String result = API_KEY_IN_URL.matcher(message).replaceAll("$1[REDACTED]$2");
        if (properties.hasApiKey()) {
            result = result.replace(properties.getApiKey(), "[REDACTED]");
        }
        return result;
    }
}
