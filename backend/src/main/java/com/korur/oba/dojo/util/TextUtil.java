package com.korur.oba.dojo.util;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Purpose:
 * Normalises the free texts a client sends before they are checked and stored, and marks hidden characters in a
 * stored text before an agent reads it.
 *
 * Bigger picture:
 * Two rules for storing, and the caller decides which field gets which:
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
 *
 * {@link #showHiddenCharacters(String)} is for reading only: the stored text keeps what was sent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-29
 */
public final class TextUtil {

    private static final Pattern VISIBLE_TEXT = Pattern.compile(CommonConstant.VISIBLE_TEXT_PATTERN);

    private TextUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Purpose:
     * Strips a required text, keeping a missing one missing.
     *
     * Bigger picture:
     * Bean validation has already refused a blank required text, so only the surrounding
     * whitespace is left to remove before the text is stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param value the text as sent, may be null
     * @return the stripped text, or null when there was none
     */
    public static String strip(String value) {
        // A missing text stays missing; there is nothing to strip.
        if (value == null) {
            return null;
        }
        // A present text loses only its surrounding whitespace.
        return value.strip();
    }

    /**
     * Purpose:
     * Strips an optional text and turns a blank one into null.
     *
     * Bigger picture:
     * An optional field gets one empty state, so a client that clears it with spaces
     * stores the same null as a client that leaves it out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param value the text as sent, may be null
     * @return the stripped text, or null when it was missing or blank
     */
    public static String blankToNull(String value) {
        // A missing or blank text is stored as null, so an optional field has one empty state.
        if (value == null || value.isBlank()) {
            return null;
        }
        // A filled text loses only its surrounding whitespace.
        return value.strip();
    }

    /**
     * Purpose:
     * Writes each character that {@link CommonConstant#VISIBLE_TEXT_PATTERN} refuses as a visible marker of its code
     * point, such as U+202E between angle brackets.
     *
     * Bigger picture:
     * A hidden character can hide or reorder words, so the reader must see that it was there. The tab and line breaks
     * stay, and marking a marked text again changes nothing. A character the pattern accepts stays as it is, also one
     * that looks blank, such as the no-break space.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param value the text as stored, may be null
     * @return the text with markers, or null when there was none
     */
    public static String showHiddenCharacters(String value) {
        // Every character the reader could not see is replaced by a marker that names it.
        return buildTextWithMarkers(value);
    }

    /** The text with a marker in place of every refused character; a missing text stays missing. */
    private static String buildTextWithMarkers(String value) {
        // A missing text has nothing to mark.
        if (value == null) {
            return null;
        }
        StringBuilder markedText = new StringBuilder(value.length());
        // Read whole code points, as a character outside the basic plane takes two chars.
        for (int index = 0; index < value.length(); index = value.offsetByCodePoints(index, 1)) {
            int codePoint = value.codePointAt(index);
            // Keep a visible character, and name a hidden one by its code point.
            if (VISIBLE_TEXT.matcher(Character.toString(codePoint)).matches()) {
                markedText.appendCodePoint(codePoint);
            } else {
                markedText.append(String.format("\u27E8U+%04X\u27E9", codePoint));
            }
        }
        return markedText.toString();
    }
}
