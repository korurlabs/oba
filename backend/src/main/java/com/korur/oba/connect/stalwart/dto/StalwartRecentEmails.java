package com.korur.oba.connect.stalwart.dto;

// 3. Java SDK
import java.util.List;

/**
 * What a look for a mail that was sent before found.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 * @param emails every copy of it among the latest mails, the newest first; empty when there is none
 * @param state  the state of the mailbox just before the look, so a mail that came since is noticed
 */
public record StalwartRecentEmails(List<StalwartEmail> emails, StalwartMailboxState state) {
}
