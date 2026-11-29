package com.wego.exception;

/**
 * The caller has asked more often, or more times, than they are allowed to.
 *
 * @contract
 *   - invariant: errorCode is "RATE_LIMITED"
 *   - post: GlobalExceptionHandler answers 429
 *   - calledBy: ChatService
 */
public class RateLimitedException extends BusinessException {

    public static final String CODE = "RATE_LIMITED";

    /**
     * @contract
     *   - pre: message is written for the user (it is sent back as is)
     */
    public RateLimitedException(String message) {
        super(CODE, message);
    }
}
