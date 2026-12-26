package com.korur.oba.connect.stalwart.dto;

// 3. Java SDK
import java.util.List;

/**
 * The sending of a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-26
 * @param id                the server's id
 * @param isCanceled        whether it was called back, so nobody gets the mail
 * @param refusedRecipients the addresses the server did not take it for, each with the reason
 */
public record StalwartSubmission(String id, boolean isCanceled, List<StalwartRefusedRecipient> refusedRecipients) {
}
