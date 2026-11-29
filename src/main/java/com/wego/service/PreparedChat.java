package com.wego.service;

/**
 * A question that passed every check and is ready to be put to the model.
 *
 * Made on the request's thread (ChatService#prepare, #prepareDemo), where a refusal is
 * still an ordinary error response; answered there too, or on another thread while the
 * answer is streamed.
 *
 * @param payload      the trip's context followed by the question, as the model gets it
 * @param searchGrounding whether the model may search the web for this question
 * @param reservedKey  the rate-limit key of the demo question that was reserved for this,
 *                     or null; given back when the question ends without an answer
 * @param label        what to call the conversation in the log (a trip id, or "demo")
 *
 * @contract
 *   - invariant: immutable
 */
public record PreparedChat(String payload, boolean searchGrounding, String reservedKey, String label) {
}
