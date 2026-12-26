package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * A mail as the server describes it. What a request did not ask for, or the mail does not have, is an empty list
 * or map here, so a reader never meets a missing one. Everything in it comes from the sender and is unchecked.
 *
 * Only the marks are null when the server did not say them. Unknown marks must not look like no marks, because a
 * deleted mail then counts as blocked. Read a mark with {@link #hasKeyword(String)}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param id            the mail's id within its mailbox
 * @param mailboxIds    the folders it is in
 * @param keywords      its marks, such as $seen, or null when the server did not say
 * @param from          who sent it
 * @param to            who it was sent to
 * @param cc            who got a copy
 * @param replyTo       where answers should go, when the sender named another address
 * @param subject       its subject, or null
 * @param receivedAt    when it reached the mailbox
 * @param preview       the beginning of its text
 * @param messageId     the id mail servers know it by
 * @param references    the ids of the conversation before it
 * @param textBody      the parts that make up its plain text
 * @param htmlBody      the parts that make up its HTML
 * @param attachments   its files
 * @param autoSubmitted the header a system marks its mail with, or null
 * @param listId        the header a mailing list marks its mail with, or null
 */
public record StalwartEmail(
        String id,
        Map<String, Boolean> mailboxIds,
        Map<String, Boolean> keywords,
        List<StalwartEmailAddress> from,
        List<StalwartEmailAddress> to,
        List<StalwartEmailAddress> cc,
        List<StalwartEmailAddress> replyTo,
        String subject,
        Instant receivedAt,
        String preview,
        List<String> messageId,
        List<String> references,
        List<StalwartEmailPart> textBody,
        List<StalwartEmailPart> htmlBody,
        List<StalwartEmailPart> attachments,
        @JsonProperty("header:Auto-Submitted:asText") String autoSubmitted,
        @JsonProperty("header:List-Id:asText") String listId
) {

    public StalwartEmail {
        mailboxIds = orEmpty(mailboxIds);
        from = orEmpty(from);
        to = orEmpty(to);
        cc = orEmpty(cc);
        replyTo = orEmpty(replyTo);
        messageId = orEmpty(messageId);
        references = orEmpty(references);
        textBody = orEmpty(textBody);
        htmlBody = orEmpty(htmlBody);
        attachments = orEmpty(attachments);
    }

    /**
     * Tells whether the mail has a mark.
     *
     * @param keyword the mark
     * @return whether it is set; false when the marks are not known
     */
    public boolean hasKeyword(String keyword) {
        // By its name among the marks of the mail
        return isMarked(keyword);
    }

    private boolean isMarked(String keyword) {
        // A mail that was read without its marks has none that are known
        return keywords != null && keywords.containsKey(keyword);
    }

    private static <T> List<T> orEmpty(List<T> list) {
        // The server leaves out a field that was not asked for or that the mail does not have
        if (list == null) {
            return List.of();
        }
        return list;
    }

    private static <T> Map<String, T> orEmpty(Map<String, T> map) {
        // The same for a field that holds several values by name
        if (map == null) {
            return Map.of();
        }
        return map;
    }
}
