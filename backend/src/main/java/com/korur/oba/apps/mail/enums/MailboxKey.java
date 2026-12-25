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

    /**
     * Builds the address of a shared mailbox. It has this form in every organization, so a mail that came from there
     * is known by it, also when the user is not in the mailbox any more.
     *
     * @param domain the domain of the user's own address
     * @return the address
     */
    public String buildSharedAddress(String domain) {
        // The part before the @ is what the web app calls it
        return value + "@" + domain;
    }
}
