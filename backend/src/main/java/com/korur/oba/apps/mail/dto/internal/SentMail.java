package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;

/**
 * A mail that was sent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param emailId           the server's id of the mail
 * @param submissionId      the id that can call it back, or null when the server no longer knows it
 * @param refusedRecipients the addresses that did not get it although the others did; almost always empty
 */
public record SentMail(String emailId, String submissionId, List<String> refusedRecipients) {
}
