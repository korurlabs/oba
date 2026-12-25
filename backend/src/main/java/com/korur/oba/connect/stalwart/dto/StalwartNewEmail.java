package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

// 3. Java SDK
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
        String subject,
        List<String> inReplyTo,
        List<String> references,
        List<Map<String, String>> textBody,
        Map<String, Map<String, String>> bodyValues,
        List<Map<String, String>> attachments
) {

    /**
     * Says whether files go with it, which the mail server reads into its memory to build the mail.
     *
     * @return whether there are any
     */
    public boolean hasFiles() {
        return attachments != null && !attachments.isEmpty();
    }
}
