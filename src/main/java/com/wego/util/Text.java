package com.wego.util;

/**
 * Small things done to text that a person typed.
 */
public final class Text {

    private Text() {
    }

    /**
     * A field left empty is no value at all.
     *
     * @contract
     *   - post: null when text is null or only white space; otherwise text without the
     *           white space around it
     */
    public static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
