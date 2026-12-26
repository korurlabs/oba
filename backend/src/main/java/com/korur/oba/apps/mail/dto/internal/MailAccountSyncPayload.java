package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.UUID;

/**
 * The outbox payload of a mail account to bring in line. It holds ids only: the member's state and address are read
 * when it is handled, so a late or repeated event does what is right by then.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param organizationId the organization
 * @param userId         the member
 */
public record MailAccountSyncPayload(UUID organizationId, UUID userId) {
}
