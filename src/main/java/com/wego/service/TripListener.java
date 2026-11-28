package com.wego.service;

/**
 * An open page that wants to hear about changes to a trip. The hub talks to this; what is
 * behind it (an HTTP response that stays open) is the web layer's business.
 *
 * Every method except close throws {@link com.wego.exception.ListenerGoneException} when
 * the page is not there any more.
 *
 * @contract
 *   - calledBy: TripEventHub, from its own threads; implementations are safe to call from
 *               several threads
 */
public interface TripListener {

    /**
     * A part of the trip was changed.
     *
     * @param area     TripArea#key()
     * @param by       the name of who changed it, or "" when not known
     * @param position the trip's position after this change (TripEventHub#position)
     */
    void changed(String area, String by, String position);

    /** Nothing happened; sent so that a connection that is gone is noticed. */
    void beat();

    /** The server ends the connection (it is shutting down). Never throws. */
    void close();
}
