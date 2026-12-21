package com.korur.oba.shrine.mention.constant.helper;

/**
 * Purpose:
 * Log messages of the mention parser when it builds its token types at startup and when it reads
 * the mentions of a text.
 * Arguments are counts and lengths only, never the text, a token or an id.
 *
 * Bigger picture:
 * Keeps the parser's log text in one place, so text that people write in any app never reaches
 * the logs.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class MentionParserLogConstant {

    private MentionParserLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TOKEN_TARGETS_BUILDING =
            "Building mention token targets by name: types={}";
    public static final String TOKEN_TARGETS_BUILT =
            "Built mention token targets by name: targets={}";

    public static final String MENTIONS_PARSING =
            "Parsing mentions: length={}";
    public static final String MENTIONS_PARSED =
            "Parsed mentions: users={}, entities={}";

    public static final String CODE_HIDING =
            "Hiding code from mention parsing: length={}";
    public static final String CODE_HIDDEN =
            "Hid code from mention parsing: hiddenCharacters={}";

    public static final String MENTIONS_COLLECTING =
            "Collecting mentions outside code: length={}";
    public static final String MENTIONS_COLLECTED =
            "Collected mentions outside code: users={}, entities={}";
}
