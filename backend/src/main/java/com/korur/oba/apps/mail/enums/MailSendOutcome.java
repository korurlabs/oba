package com.korur.oba.apps.mail.enums;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * What became of a mail that was to be sent. A mail goes to all of its recipients or to none as long as it can still
 * be stopped, so one address that cannot get it keeps it from everybody.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public enum MailSendOutcome {

    SENT("sent"),
    // Nobody got it: the mail server sends nothing outside the organization.
    RECIPIENT_OUTSIDE("recipientOutside"),
    // Nobody got it: an address has no mailbox.
    RECIPIENT_REFUSED("recipientRefused");

    private final String value;

    MailSendOutcome(String value) {
        this.value = value;
    }

    // Returns the name the web app knows the outcome by.
    @JsonValue
    public String getValue() {
        return value;
    }
}
