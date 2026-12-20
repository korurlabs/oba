package com.korur.oba.connect.apple.apns.event;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Apple refused the push certificate of an organization's Apple connection, and the connection was marked
 * FAILING.
 *
 * Bigger picture:
 * Published in the transaction that marks the connection, so a listener acts only once the status is
 * committed. The connect layer knows no app; the device domain turns the event into an incident.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param organizationId the organization of the connection
 * @param connectionId   the connection whose certificate Apple refused
 */
public record ApnsCertificateRejectedEvent(UUID organizationId, UUID connectionId) {
}
