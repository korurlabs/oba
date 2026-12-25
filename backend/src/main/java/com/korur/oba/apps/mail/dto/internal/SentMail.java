package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailSendOutcome;

/**
 * What became of a mail that was to be sent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 * @param emailId            the server's id of the mail
 * @param submissionId       the id that can call it back, or null when nothing was sent or the server forgot it
 * @param isByEarlierRequest whether an earlier request with the same id handed it over
 * @param outcome            whether it was sent, and otherwise what kept it from everybody
 * @param refusedRecipients  the addresses that did not get it; when it was sent the others did
 */
public record SentMail(String emailId, String submissionId, boolean isByEarlierRequest, MailSendOutcome outcome,
                       List<String> refusedRecipients) {

    /**
     * Tells whether the mail went out.
     *
     * @return whether anybody gets it
     */
    public boolean isSent() {
        return outcome == MailSendOutcome.SENT;
    }
}
