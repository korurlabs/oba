package com.korur.oba.apps.mail.enums;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Where an event takes place.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public enum MailboxEventPlace {

    /** Online. */
    CHAT("chat"),
    /** At an address or in a room. */
    OFFICE("office"),
    /** Neither: time the user keeps free. */
    PRIVATE("private");

    private final String value;

    MailboxEventPlace(String value) {
        this.value = value;
    }

    /**
     * Returns the name the web app knows the place by, in lower case.
     */
    @JsonValue
    public String getValue() {
        return value;
    }
}
