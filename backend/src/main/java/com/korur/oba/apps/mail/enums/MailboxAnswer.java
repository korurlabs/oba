package com.korur.oba.apps.mail.enums;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * How the user answered a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public enum MailboxAnswer {

    REPLIED("replied"),
    ACCEPTED("accepted"),
    DECLINED("declined");

    private final String value;

    MailboxAnswer(String value) {
        this.value = value;
    }

    // Returns the name the web app knows the answer by, in lower case.
    @JsonValue
    public String getValue() {
        return value;
    }
}
