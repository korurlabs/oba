package com.korur.oba.connect.apple.event;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;

/**
 * Purpose:
 * A credential of an organization's Apple connection ends within the alert lead or has ended.
 *
 * Bigger picture:
 * Published by the daily check after it stored the connection's status, once per ending credential and
 * day. The connect layer knows no app; the device domain turns the event into a ticket, at most one open
 * per credential of a connection.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param organizationId the organization of the connection
 * @param connectionId   the connection
 * @param credential     the credential that ends
 * @param notAfter       when it ends
 */
public record AppleCredentialEndingEvent(UUID organizationId, UUID connectionId, AppleExpiringCredential credential,
                                         Instant notAfter) {
}
