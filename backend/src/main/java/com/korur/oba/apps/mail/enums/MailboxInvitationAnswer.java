package com.korur.oba.apps.mail.enums;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonValue;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;

/**
 * How the user answers an invitation.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public enum MailboxInvitationAnswer {

    ACCEPTED("accepted", MailboxConstant.KEYWORD_ACCEPTED),
    DECLINED("declined", MailboxConstant.KEYWORD_DECLINED);

    private final String value;
    private final String keyword;

    MailboxInvitationAnswer(String value, String keyword) {
        this.value = value;
        this.keyword = keyword;
    }

    /**
     * Returns the name the web app and the calendar both know the answer by.
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * Returns the mark the answered mail gets.
     */
    public String getKeyword() {
        return keyword;
    }
}
