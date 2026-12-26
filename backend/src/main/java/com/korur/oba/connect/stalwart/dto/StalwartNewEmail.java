package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A mail to create, with the names JMAP gives its fields.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param messageId   the id it carries to its recipients, or null to let the server make one
 * @param mailboxIds  the folders to put it in
 * @param keywords    its marks
 * @param from        who it is from
 * @param to          who it is for
 * @param cc          who else gets it; nobody when null
 * @param subject     its subject
 * @param inReplyTo   the message it answers, or null
 * @param references  the conversation it belongs to, or null
 * @param textBody    the part that is its text
 * @param bodyValues  the text, by the id of its part
 * @param attachments its files, or null
 */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StalwartNewEmail(
        List<String> messageId,
        Map<String, Boolean> mailboxIds,
        Map<String, Boolean> keywords,
        List<StalwartEmailAddress> from,
        List<StalwartEmailAddress> to,
        // Without anybody in it the mail gets no such header
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<StalwartEmailAddress> cc,
        String subject,
        List<String> inReplyTo,
        List<String> references,
        List<Map<String, String>> textBody,
        Map<String, Map<String, String>> bodyValues,
        List<Map<String, String>> attachments
) {

    public StalwartNewEmail {
        // Most mails have nobody in Cc
        if (cc == null) {
            cc = List.of();
        }
    }

    /**
     * Lists everybody who gets the mail. A mail goes to all of them or to none.
     *
     * @return the people in To, and after them the ones in Cc
     */
    public List<StalwartEmailAddress> listRecipients() {
        List<StalwartEmailAddress> recipients = new ArrayList<>(to);
        // The server treats both alike; only the header differs
        recipients.addAll(cc);
        return recipients;
    }

    /**
     * Says whether files go with it, which the mail server reads into its memory to build the mail.
     *
     * @return whether there are any
     */
    public boolean hasFiles() {
        return attachments != null && !attachments.isEmpty();
    }
}
