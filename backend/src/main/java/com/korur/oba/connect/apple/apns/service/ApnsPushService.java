package com.korur.oba.connect.apple.apns.service;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Wakes a Mac with an MDM push, with the push certificate of its organization's Apple connection, and acts
 * on Apple's answer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.connect.apple.apns.service.impl.ApnsPushServiceImpl
 */
public interface ApnsPushService {

    /**
     * Purpose:
     * Pushes the Mac of an enrollment of the organization.
     *
     * Bigger picture:
     * Runs from the outbox after the command's transaction committed. A token Apple refuses is cleared so
     * it is not pushed again; a refused certificate marks the connection FAILING, which raises an incident.
     * An enrollment that is no longer ACTIVE or has no token is skipped, since its Mac is not woken by
     * Ulak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization that manages the Mac
     * @param enrollmentId   the enrollment to wake
     * @throws com.korur.oba.dojo.exception.external.ThirdPartyException UPS_APPLE_APNS_UNAVAILABLE when Apple
     *         could not be reached or stayed busy, so the outbox retries later
     * @throws com.korur.oba.dojo.exception.external.InternalProcessException UPS_APPLE_APNS_CERTIFICATE_REJECTED,
     *         UPS_APPLE_APNS_PUSH_REFUSED or STA_APPLE_APNS_CERTIFICATE_MISSING when a retry cannot help
     */
    void pushEnrollment(UUID organizationId, UUID enrollmentId);
}
