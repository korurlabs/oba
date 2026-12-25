package com.korur.oba.apps.mail.util;

/**
 * Cleans a text of a received mail before it goes into a header of a mail Oba sends. A line break in it could start
 * another header, such as one more recipient.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class MailHeaderTextUtil {

    private MailHeaderTextUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Puts a text on one line and shortens it.
     *
     * @param text      the text, or null
     * @param maxLength the most characters to keep
     * @return the text with one space for its control characters in a row, or null when there is none
     */
    public static String clean(String text, int maxLength) {
        // A mail needs neither a subject nor a name
        String line = toOneLine(text);
        // What is longer than a typed one may be is cut
        return shorten(line, maxLength);
    }

    private static String toOneLine(String text) {
        // Without a text there is nothing to clean
        if (text == null) {
            return null;
        }
        return text.replaceAll("[\\p{Cc}\\u2028\\u2029]+", " ").strip();
    }

    private static String shorten(String line, int maxLength) {
        // Most texts fit
        if (line == null || line.length() <= maxLength) {
            return line;
        }
        // A letter of two characters, such as an emoji, is kept whole or not at all
        if (Character.isHighSurrogate(line.charAt(maxLength - 1))) {
            return line.substring(0, maxLength - 1);
        }
        return line.substring(0, maxLength);
    }
}
