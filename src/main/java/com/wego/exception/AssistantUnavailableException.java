package com.wego.exception;

/**
 * The assistant could not answer: the model did not reply, or took too long.
 *
 * Carries no detail for the user on purpose. What went wrong is in the log;
 * the response only says that it failed and whether it was a timeout.
 *
 * @contract
 *   - post: GlobalExceptionHandler answers 504 when timedOut, 503 otherwise
 *   - calledBy: ChatService
 */
public class AssistantUnavailableException extends RuntimeException {

    private final boolean timedOut;

    /**
     * @contract
     *   - pre: cause != null
     */
    public AssistantUnavailableException(boolean timedOut, Throwable cause) {
        super(timedOut ? "The assistant timed out" : "The assistant is unavailable", cause);
        this.timedOut = timedOut;
    }

    public boolean isTimedOut() {
        return timedOut;
    }
}
