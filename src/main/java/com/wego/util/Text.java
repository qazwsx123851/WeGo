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

    /**
     * Text a person typed, made safe to put on one line among other text (a name in a
     * list, a field in what the assistant is given): no line breaks or tabs to start a
     * new line with, no invisible characters, no runs of spaces, and no longer than it
     * may be.
     *
     * @contract
     *   - post: "" when input is null
     *   - post: no \r, \n, \t and no format characters (zero-width and the like);
     *           runs of spaces are one space; no space at either end
     *   - post: at most maxLength characters
     */
    public static String oneLine(String input, int maxLength) {
        if (input == null) {
            return "";
        }
        String line = input.replaceAll("[\\r\\n\\t]", " ")
                .replaceAll("[\\p{Cf}]", "")
                .replaceAll(" {2,}", " ")
                .trim();
        return line.length() > maxLength ? line.substring(0, maxLength) : line;
    }
}
