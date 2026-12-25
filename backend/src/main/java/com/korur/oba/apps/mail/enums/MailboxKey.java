package com.korur.oba.apps.mail.enums;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The mailboxes of the Mail app: the user's own and the ones teams share. A shared mailbox is found by the first
 * part of its address, so {@link #INFO} is the group info@ of the user's own domain.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public enum MailboxKey {

    OWN("own"),
    INFO("info"),
    SALES("sales");

    private final String value;

    MailboxKey(String value) {
        this.value = value;
    }

    // Returns the name the web app knows the mailbox by.
    @JsonValue
    public String getValue() {
        return value;
    }
}
