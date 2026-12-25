package com.korur.oba.connect.stalwart.dto;

// 3. Java SDK
import java.util.List;

/**
 * The sending of a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param id                the server's id
 * @param isCanceled        whether it was called back, so nobody gets the mail
 * @param refusedRecipients the addresses it could not be delivered to, such as a mailbox that does not exist
 */
public record StalwartSubmission(String id, boolean isCanceled, List<String> refusedRecipients) {
}
