package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;

/**
 * Purpose:
 * Read side of the device enrollments, for other domains that must know whether an organization still
 * has Macs under management.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceEnrollmentQueryServiceImpl
 */
public interface DeviceEnrollmentQueryService {

    /**
     * Purpose:
     * Tells whether the organization has an enrollment that is PENDING, AUTHENTICATED or ACTIVE.
     *
     * Bigger picture:
     * Such an enrollment is a Mac that holds, or is about to use, an identity issued by the
     * organization's device CA and escrows its recovery key to the organization's escrow key. Only an
     * INACTIVE enrollment no longer needs either.
     *
     * @param organizationId the organization
     * @return true when at least one enrollment of the organization is not INACTIVE
     */
    boolean hasOpenEnrollment(UUID organizationId);

    /**
     * Purpose:
     * Finds the live enrollment request of an organization for a ClientIdentifier hash.
     *
     * Bigger picture:
     * An ACME order names the ClientIdentifier its enrollment profile carried. Only a request of the
     * connection's organization that is unused and unexpired may start an order, so a ClientIdentifier of
     * another organization, a spent one or a stale one never reaches issuance.
     *
     * @param organizationId         the organization of the ACME connection
     * @param clientIdentifierSha256 the SHA-256 of the ClientIdentifier, lowercase hex
     * @return the request, empty when none is live for that organization
     */
    Optional<LiveEnrollmentRequest> findLiveRequest(UUID organizationId, String clientIdentifierSha256);
}
