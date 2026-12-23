package com.wego.service.external;

/**
 * A service outside this application did not give what was asked of it: Google Maps,
 * the exchange rates, the weather, the file storage, the model.
 *
 * Each service has its own exception and its own error codes. What they share is the
 * {@link Reason}: the handful of ways a call can go wrong that the rest of the
 * application tells apart. Whoever answers a request looks at the reason, not at which
 * service it was or what its code is.
 *
 * @contract
 *   - invariant: reason and errorCode are never null
 *   - invariant: getMessage() is for the log. Only for NOT_FOUND and REFUSED does it say
 *                something about what the caller asked; for the others it may hold
 *                addresses and upstream text, and is not shown to anyone.
 */
public abstract class ExternalServiceException extends RuntimeException {

    /** Why the call gave nothing. */
    public enum Reason {
        /** The service answered: there is no such thing. An answer, not a failure. */
        NOT_FOUND,
        /** The service will not take what was asked (an unknown currency, a date too far ahead). */
        REFUSED,
        /** The service says we ask too often. */
        BUSY,
        /** The service cannot be asked right now (timed out, circuit open, nothing kept from before). */
        UNAVAILABLE,
        /** Anything else: it answered with an error, or with something that cannot be read. */
        FAILED
    }

    private final Reason reason;
    private final String errorCode;

    /**
     * @contract
     *   - pre: reason != null, errorCode != null
     *   - pre: cause may be null
     */
    protected ExternalServiceException(Reason reason, String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.errorCode = errorCode;
    }

    public Reason reason() {
        return reason;
    }

    /** The service's own code for what happened, e.g. PLACE_NOT_FOUND. */
    public String getErrorCode() {
        return errorCode;
    }
}
