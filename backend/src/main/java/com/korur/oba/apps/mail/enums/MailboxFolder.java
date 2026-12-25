package com.korur.oba.apps.mail.enums;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonValue;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;

/**
 * The folders of the Mail app and the role each has on the mail server. A role is the same in every mailbox and
 * language, where the folder's name is not.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public enum MailboxFolder {

    INBOX("inbox", "inbox"),
    LATER("later", "snoozed"),
    DRAFTS("drafts", "drafts"),
    SENT("sent", "sent"),
    ARCHIVE("archive", "archive"),
    // Mail kept out of the inbox. Moving mail in or out also teaches the server's spam filter.
    BLOCKED("blocked", "junk"),
    // Deleted mail, until the mail server empties it.
    TRASH("trash", MailboxConstant.ROLE_TRASH);

    private final String value;
    private final String role;

    MailboxFolder(String value, String role) {
        this.value = value;
        this.role = role;
    }

    // Returns the name the web app knows the folder by.
    @JsonValue
    public String getValue() {
        return value;
    }

    // Returns the folder's role on the mail server.
    public String getRole() {
        return role;
    }
}
