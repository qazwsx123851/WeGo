package com.wego.controller.web;

import java.util.regex.Pattern;

/**
 * The token in the address of an invite link or a share link.
 *
 * Checked before anything is looked up with it: what cannot be a token is answered as
 * "this link cannot be used" without asking the database, and never reaches a log line.
 */
final class LinkToken {

    private static final Pattern SHAPE = Pattern.compile("[A-Za-z0-9_-]+");
    private static final int MAX_LENGTH = 64;

    private LinkToken() {
    }

    /**
     * @contract
     *   - post: true only for 1 to 64 characters of URL-safe Base64 (letters, digits, - and _)
     */
    static boolean looksValid(String token) {
        return token != null && token.length() <= MAX_LENGTH && SHAPE.matcher(token).matches();
    }
}
