package com.korur.oba.dojo.util;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Normalises the free texts a client sends before they are checked and stored.
 *
 * Two rules, and the caller decides which field gets which:
 *
 * - {@link #strip(String)} for a required text: bean validation has already refused a
 *   blank one, so only the surrounding whitespace is left to remove.
 * - {@link #blankToNull(String)} for an optional text: a blank value becomes null, so the
 *   field has one empty state and a client clearing it with spaces stores the same null as
 *   a client leaving it out.
 *
 * Both use {@link String#strip()}, which removes Unicode whitespace as
 * {@link Character#isWhitespace(int)} defines it, so a text pasted with an em space at its
 * end is stored the same as a typed one.
 */
public final class TextUtil {

    private TextUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Strips a required text, keeping a missing one missing.
     *
     * @param value the text as sent, may be null
     * @return the stripped text, or null when there was none
     */
    public static String strip(String value) {
        // A missing text stays missing; there is nothing to strip.
        if (value == null) {
            return null;
        }
        return value.strip();
    }

    /**
     * Strips an optional text and turns a blank one into null.
     *
     * @param value the text as sent, may be null
     * @return the stripped text, or null when it was missing or blank
     */
    public static String blankToNull(String value) {
        // A missing or blank text is stored as null, so an optional field has one empty state.
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
