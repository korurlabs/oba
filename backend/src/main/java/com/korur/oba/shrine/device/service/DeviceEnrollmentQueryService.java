package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceSignerEnrollment;
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;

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
     * Finds the ACTIVE enrollment of a device of the organization, the identity the Mac answers under
     * now. It carries the Mac's push and bootstrap secrets, so a response leaves them out.
     *
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return the enrollment, empty when the device has no ACTIVE one in the organization
     */
    Optional<DeviceEnrollment> findActiveEnrollment(UUID organizationId, UUID deviceId);

    /**
     * Purpose:
     * Lists the ACTIVE enrollments of every organization that are due for their inventory commands.
     *
     * Bigger picture:
     * An enrollment is due when it was not asked for DeviceInformation after the cut-off and has no
     * DeviceInformation command still waiting, so a new enrollment is due at once and an offline Mac
     * never takes a place in the batch. Newest enrollments come first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param askedBefore the cut-off: a command queued after it counts as recent
     * @param limit       the most enrollments to return
     * @return the due enrollments
     */
    List<DeviceEnrollment> listDueForInventory(Instant askedBefore, int limit);

    /**
     * Purpose:
     * Finds the enrollment an identity certificate was issued for.
     *
     * Bigger picture:
     * Issuance records the certificate's fingerprint on the PENDING enrollment, so a certificate with no
     * row was never issued through enrollment, even when a device CA signed it. The caller compares the
     * enrollment's organization with the path connection's before it trusts the message.
     *
     * @param identityCertificateSha256 the SHA-256 of the certificate's DER in lowercase hex
     * @return the enrollment, empty when no enrollment has that certificate
     */
    Optional<DeviceSignerEnrollment> findSignerEnrollment(String identityCertificateSha256);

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

    /**
     * Purpose:
     * Lists the ACTIVE enrollments of every organization whose identity certificate ends before a time
     * while no renewal is under way.
     *
     * Bigger picture:
     * Read by the daily run over identity certificates, which raises one ticket per Mac that would drop
     * out of management. Each enrollment carries its own organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param endsBefore the end of the window
     * @return the enrollments, soonest end first
     */
    List<DeviceEnrollment> listEndingWithoutRenewal(Instant endsBefore);
}
