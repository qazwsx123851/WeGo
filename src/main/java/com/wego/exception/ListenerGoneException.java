package com.wego.exception;

/**
 * Whoever was receiving a streamed answer is not there any more: the browser closed the
 * connection, or the stream ran into its time limit.
 *
 * Thrown by the receiving end to make the producer stop. It is not a failure of the
 * producer and is never shown to anyone.
 *
 * @contract
 *   - calledBy: the sink of a stream (EmitterSink); caught by ChatStreamService
 *   - invariant: GeminiClient does not count it as a failed call
 */
public class ListenerGoneException extends RuntimeException {

    public ListenerGoneException() {
        super("The listener of the stream is gone");
    }

    public ListenerGoneException(Throwable cause) {
        super("The listener of the stream is gone", cause);
    }
}
