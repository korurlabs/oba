package com.korur.oba.apps.kazan.chat.constant.helper;

/**
 * Purpose:
 * Log messages of the chat text helper when it finds typed ticket keys, when it renders a chat text
 * for reading, and when it cuts a text. Arguments are counts and lengths only, never the text, a
 * ticket key or label, a name, an email address or a suffix.
 *
 * Bigger picture:
 * Keeps the helper's log text in one place, so what people write in chat never reaches the logs.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class ChatTextHelperLogConstant {

    private ChatTextHelperLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TICKET_KEYS_EXTRACTING =
            "Extracting typed ticket keys: length={}";
    public static final String TICKET_KEYS_EXTRACTED =
            "Extracted typed ticket keys: keys={}";

    public static final String TYPED_TICKET_KEYS_FINDING =
            "Finding ticket keys outside code and mentions: length={}";
    public static final String TYPED_TICKET_KEYS_FOUND =
            "Found ticket keys outside code and mentions: keys={}";

    public static final String TICKET_KEY_NORMALIZING =
            "Normalizing ticket key: length={}";
    public static final String TICKET_KEY_NORMALIZED =
            "Normalized ticket key: normalizedLength={}";

    public static final String TEXT_RENDERING =
            "Rendering chat text: length={}, users={}, ticketLabels={}";
    public static final String TEXT_RENDERED =
            "Rendered chat text: renderedLength={}";

    public static final String USERS_RENDERING =
            "Rendering the users of a chat text: length={}, users={}";
    public static final String USERS_RENDERED =
            "Rendered the users of a chat text: renderedLength={}";

    public static final String PEOPLE_TEXTS_BUILDING =
            "Building texts for mentioned users: mentionedUsers={}, users={}";
    public static final String PEOPLE_TEXTS_BUILT =
            "Built texts for mentioned users: texts={}, unknownMembers={}";

    public static final String TICKET_TEXTS_BUILDING =
            "Building texts for mentioned tickets: mentionedTickets={}, ticketLabels={}";
    public static final String TICKET_TEXTS_BUILT =
            "Built texts for mentioned tickets: texts={}, unknownTickets={}";

    public static final String TEXT_TRUNCATING =
            "Truncating text: length={}, maxLength={}";
    public static final String TEXT_TRUNCATED =
            "Truncated text: truncatedLength={}";

    public static final String TEXT_CUTTING =
            "Cutting text to length: length={}, maxLength={}";
    public static final String TEXT_CUT =
            "Cut text to length: outcomeLength={}";
}
