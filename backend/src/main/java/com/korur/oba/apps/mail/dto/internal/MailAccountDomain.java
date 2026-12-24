package com.korur.oba.apps.mail.dto.internal;

/**
 * The domains of an organization's mail accounts. Both are the same, except while a mail server is tried out at a
 * domain of its own.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param emailDomain the domain of the members' addresses in Oba
 * @param mailDomain  the domain of their mailboxes
 */
public record MailAccountDomain(String emailDomain, String mailDomain) {
}
