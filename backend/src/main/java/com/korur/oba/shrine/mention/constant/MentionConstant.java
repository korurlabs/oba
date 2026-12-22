package com.korur.oba.shrine.mention.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.regex.Pattern;

// 4. Internal

/**
 * Column sizes, read, sync and request bounds, the sync lock key, startup messages, token grammar and
 * validation messages of the entity mention domain.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public final class MentionConstant {

    private MentionConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Columns ---
    // The width of the source_type and target_type columns.
    public static final int TYPE_MAX_LENGTH = 32;
    // The width of the target_label column; wide enough for a ticket's key and title.
    public static final int TARGET_LABEL_MAX_LENGTH = 600;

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
    // Most mention rows read for one target, so one request cannot load unbounded rows and provider lookups.
    public static final int MENTIONED_IN_MAX_ROWS = 500;

    // --- Sync ---
    // Most targets stored from one text, so one save cannot cause unbounded rows and provider lookups.
    public static final int SYNC_MAX_TEXT_TARGETS = 500;
    // Names the lock of one source (organization, source type, source id), so two saves of the same source
    // cannot both insert the same mention.
    public static final String SYNC_LOCK_KEY = "entity-mentions:%s:%s:%s";

    // --- Resolve request ---
    // Fewest items one request may ask for; a request without items has nothing to resolve.
    public static final int RESOLVE_ITEMS_MIN_SIZE = 1;
    // Most items one request may ask for, counted as sent, before repeats are dropped.
    public static final int RESOLVE_ITEMS_MAX_SIZE = 100;

    // --- Targets request ---
    // Fewest characters of a search text; a single one matches too much to be useful.
    public static final int TARGETS_SEARCH_MIN_LENGTH = 2;
    // Most characters of a search text.
    public static final int TARGETS_SEARCH_MAX_LENGTH = 100;
    // Refuses control characters: the providers trim them away, so a text of only those would match
    // everything, and PostgreSQL text can not hold NUL.
    public static final String TARGETS_SEARCH_REGEX = "^\\P{Cntrl}*$";
    // Most results per type, not over all types together.
    public static final int TARGETS_MAX_AMOUNT = 20;
    // Results per type when the request names no amount.
    public static final int TARGETS_DEFAULT_AMOUNT = 10;

    // --- Validation messages ---
    public static final String TYPE_REQUIRED_MESSAGE = "A mention type is required";
    public static final String ID_REQUIRED_MESSAGE = "An id is required";
    public static final String ITEMS_REQUIRED_MESSAGE = "The mention items are required";
    public static final String ITEMS_SIZE_MESSAGE =
            "Give " + RESOLVE_ITEMS_MIN_SIZE + " to " + RESOLVE_ITEMS_MAX_SIZE + " mention items";
    public static final String ITEM_REQUIRED_MESSAGE = "A mention item can not be empty";
    public static final String TARGETS_SEARCH_REQUIRED_MESSAGE = "A search text is required";
    public static final String TARGETS_SEARCH_SIZE_MESSAGE =
            "Search must be " + TARGETS_SEARCH_MIN_LENGTH + " to " + TARGETS_SEARCH_MAX_LENGTH + " characters";
    public static final String TARGETS_SEARCH_CONTROL_CHARACTER_MESSAGE = "Search can not contain control characters";
    public static final String TARGETS_AMOUNT_MAX_MESSAGE = "amount cannot exceed " + TARGETS_MAX_AMOUNT;
    public static final String TARGETS_TYPE_EMPTY_MESSAGE = "A mention type can not be empty";
}
