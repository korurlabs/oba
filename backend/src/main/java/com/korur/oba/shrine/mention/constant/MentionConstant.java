package com.korur.oba.shrine.mention.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.regex.Pattern;

// 4. Internal

/**
 * Column sizes, read bounds, startup messages, token grammar and validation messages of the entity
 * mention domain.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-21
 */
public final class MentionConstant {

    private MentionConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Columns ---
    // The width of the source_type and target_type columns.
    public static final int TYPE_MAX_LENGTH = 32;

    // --- MentionProviderRegistry ---
    public static final String PROVIDER_DUPLICATE =
            "Two mention providers serve the type %s: %s and %s; each type must have exactly one.";
    public static final String PROVIDER_MISSING =
            "No mention provider serves the types %s; each type must have exactly one.";

    // --- MentionParser ---
    // A fenced block, up to its closing fence or the end of the text; a token inside code is plain text.
    public static final Pattern FENCED_CODE_PATTERN = Pattern.compile("```[\\s\\S]*?(?:```|\\z)");
    // An inline code span on one line, read after the fenced blocks are hidden.
    public static final Pattern INLINE_CODE_PATTERN = Pattern.compile("`[^`\\n]+`");
    // Replaces each code character, so the text keeps its length and positions.
    public static final char CODE_MASK_CHARACTER = ' ';
    // The target that mentions every member.
    public static final String MENTION_EVERYONE = "everyone";
    // The target that mentions the members who are online.
    public static final String MENTION_HERE = "here";
    // A UUID in either case, because stored tokens may hold both.
    private static final String UUID_REGEX =
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    // One pattern for the user, typed entity and legacy ticket forms, so matches keep the text order across forms.
    public static final Pattern MENTION_TOKEN_PATTERN = Pattern.compile(
            "<@(" + MENTION_EVERYONE + "|" + MENTION_HERE + "|" + UUID_REGEX + ")>"
                    + "|<#([a-z_]{1," + TYPE_MAX_LENGTH + "}):(" + UUID_REGEX + ")>"
                    + "|<#(" + UUID_REGEX + ")>");
    // The user ID, "everyone" or "here" of a user token.
    public static final int USER_TARGET_GROUP = 1;
    // The type name of a typed entity token.
    public static final int ENTITY_TYPE_GROUP = 2;
    // The entity ID of a typed entity token.
    public static final int ENTITY_ID_GROUP = 3;
    // The ticket ID of a legacy token, which names no type.
    public static final int LEGACY_TICKET_ID_GROUP = 4;

    // --- Mentioned in ---
    // The most mention rows read for one target, newest first, so a much-mentioned object cannot
    // make one request load an unbounded number of rows and provider lookups.
    public static final int MENTIONED_IN_MAX_ROWS = 500;

    // --- Validation messages ---
    public static final String TYPE_REQUIRED_MESSAGE = "A mention type is required";
    public static final String ID_REQUIRED_MESSAGE = "An id is required";
}
