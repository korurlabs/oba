package com.korur.oba.connect.stalwart.dto;

/**
 * Which mails of a mailbox to list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 * @param mailboxId     the folder
 * @param search        words to find in the names and the text, or blank for every mail
 * @param unreadOnly    whether to leave out what was read
 * @param withoutDrafts whether to leave out drafts
 */
public record StalwartEmailFilter(String mailboxId, String search, boolean unreadOnly, boolean withoutDrafts) {
}
