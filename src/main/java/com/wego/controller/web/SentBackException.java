package com.wego.controller.web;

/**
 * The person may not do here what they asked for, and is sent back to a page of theirs
 * with the reason: a viewer opening the form for a new stop, someone who is not the owner
 * opening the trip's settings.
 *
 * These are reached by typing an address or from a page that is out of date; the page
 * itself offers the action only to those who may take it.
 *
 * @contract
 *   - post: WebExceptionHandler answers with a redirect to the page and the reason as its
 *           `error` message (an htmx request is told to go there)
 */
public class SentBackException extends RuntimeException {

    private final String page;

    /**
     * @contract
     *   - pre: page starts with "/" and is a page the person may see
     *   - pre: reason is written for the person
     */
    public SentBackException(String page, String reason) {
        super(reason);
        this.page = page;
    }

    public String page() {
        return page;
    }
}
