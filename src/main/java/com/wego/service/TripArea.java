package com.wego.service;

/**
 * The parts of a trip that a change can touch, as an open page is told about them
 * (docs/software-design-document.md, ADR-008). A page listens for the parts it shows.
 *
 * @contract
 *   - invariant: key() is what the browser receives and what templates name in
 *                data-live-area; it never changes for a constant
 */
public enum TripArea {

    /** Stops: added, edited, deleted, reordered, travel times recalculated. */
    ROUTE("route"),
    /** Shared expenses, and what has been marked as paid. */
    EXPENSES("expenses"),
    TODOS("todos"),
    DOCUMENTS("documents"),
    /** Who is on the trip and in which role, including people without an account. */
    MEMBERS("members"),
    /** The trip itself: its name, dates, cover; or that it is gone. */
    TRIP("trip");

    private final String key;

    TripArea(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
