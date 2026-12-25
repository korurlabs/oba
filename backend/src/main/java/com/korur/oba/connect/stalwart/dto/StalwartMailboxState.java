package com.korur.oba.connect.stalwart.dto;

/**
 * How far a mailbox was changed when it was looked at. The server compares it before it changes the mailbox, and does
 * nothing when somebody else was faster.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 * @param emails   the state of its mails
 * @param sendings the state of its sendings
 */
public record StalwartMailboxState(String emails, String sendings) {
}
