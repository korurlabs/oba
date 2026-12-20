package com.korur.oba.connect.apple.apns.service;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Makes a push certificate Apple refused visible: on the connection's status, and through an event the
 * device domain turns into an incident.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.connect.apple.apns.service.impl.ApnsCertificateAlertServiceImpl
 */
public interface ApnsCertificateAlertService {

    /**
     * Purpose:
     * Sets the organization's connection FAILING with the refused certificate's error code and publishes
     * {@link com.korur.oba.connect.apple.apns.event.ApnsCertificateRejectedEvent}.
     *
     * Bigger picture:
     * Runs in a transaction of its own, so the status commits even though the outbox event that found the
     * refusal ends as failed, and the event's listeners act only after that commit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the connection
     * @param connectionId   the connection whose certificate Apple refused
     */
    void markCertificateRejected(UUID organizationId, UUID connectionId);
}
