package com.wego.exception;

/**
 * Exception thrown when user lacks permission for an operation.
 *
 * @contract
 *   - pre: message is written for the person who was refused (it is shown to them)
 *   - post: errorCode is "ACCESS_DENIED"
 */
public class ForbiddenException extends BusinessException {

    private static final String ERROR_CODE = "ACCESS_DENIED";

    public ForbiddenException(String message) {
        super(ERROR_CODE, message);
    }
}
