package com.korur.oba.connect.stalwart.dto;

/**
 * A folder of a mailbox; JMAP calls it a mailbox.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param id           the folder's id
 * @param role         what the folder is for, such as inbox or trash; null for one the user made
 * @param totalEmails  how many mails are in it
 * @param unreadEmails how many of them are unread
 */
public record StalwartMailbox(String id, String role, int totalEmails, int unreadEmails) {
}
