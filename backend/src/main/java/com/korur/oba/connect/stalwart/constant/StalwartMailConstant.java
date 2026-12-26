package com.korur.oba.connect.stalwart.constant;

// 3. Java SDK
import java.util.List;

/**
 * What Oba asks the mail server for, so an answer never holds more of a mail than is shown.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartMailConstant {

    private StalwartMailConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final List<String> MAILBOX_PROPERTIES = List.of("id", "role", "totalEmails", "unreadEmails");

    // The marks of a mail that was read, and of one that is still being written.
    public static final String KEYWORD_SEEN = "$seen";
    public static final String KEYWORD_DRAFT = "$draft";

    public static final List<String> SUMMARY_PROPERTIES = List.of("id", "mailboxIds", "keywords", "from", "to",
            "cc", "subject", "receivedAt", "preview");

    public static final List<String> DETAIL_PROPERTIES = List.of("id", "mailboxIds", "keywords", "from", "to",
            "cc", "replyTo", "subject", "receivedAt", "preview", "messageId", "references", "textBody", "htmlBody",
            "attachments", "header:Auto-Submitted:asText", "header:List-Id:asText");

    public static final List<String> TEXT_PROPERTIES = List.of("id", "bodyValues");

    // What a mail is recognised by, and how many are looked through for it: more than anyone sends within a retry.
    public static final List<String> IDENTITY_PROPERTIES = List.of("id", "messageId", "mailboxIds",
            "receivedAt");
    public static final int RECENT_LIMIT = 50;

    // What a mail is looked through for a file with.
    public static final List<String> FILE_PROPERTIES = List.of("id", "attachments");

    public static final List<String> PART_PROPERTIES = List.of("partId", "blobId", "size", "name", "type");
}
