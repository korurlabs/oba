package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;

/**
 * Purpose:
 * Reads and writes the ClientIdentifiers handed to Macs that ask to enroll.
 *
 * Bigger picture:
 * A Mac presents its ClientIdentifier before the organization is known, so the request is found by
 * the hash of the value, which is unique across all organizations.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface DeviceEnrollmentRequestRepository
        extends JpaRepository<DeviceEnrollmentRequest, UUID>, JpaSpecificationExecutor<DeviceEnrollmentRequest> {

    /**
     * Purpose:
     * Finds the request of a ClientIdentifier by the SHA-256 hash of the value.
     *
     * Bigger picture:
     * The caller hashes the value the Mac presents; the value itself is never stored, so a read of the
     * database cannot replay it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param clientIdentifierSha256 the hash in lowercase hex
     * @return the request, empty when no request has that hash
     */
    Optional<DeviceEnrollmentRequest> findByClientIdentifierSha256(String clientIdentifierSha256);

    /**
     * Purpose:
     * Ends every open enrollment request of a serial number in the organization.
     *
     * Bigger picture:
     * Runs when the Mac's management ends, so an ACME order started before cannot issue a new identity
     * afterwards. Setting the expiry to now ends the request without marking it used.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the Mac
     * @param serialNumber   the serial number of the Mac
     * @param now            the time of the change
     * @return the number of requests ended
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE DeviceEnrollmentRequest r SET r.expiresAt = :now, r.updatedAt = :now"
            + " WHERE r.organizationId = :organizationId AND r.serialNumber = :serialNumber"
            + " AND r.usedAt IS NULL AND r.expiresAt > :now")
    int expireOpenRequests(@Param("organizationId") UUID organizationId, @Param("serialNumber") String serialNumber,
            @Param("now") Instant now);

    /**
     * Purpose:
     * Finds a request of the organization by its id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id             the request id
     * @param organizationId the organization
     * @return the request, empty when the organization has none with the id
     */
    Optional<DeviceEnrollmentRequest> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Marks every unused request of a Mac's serial as used.
     *
     * Bigger picture:
     * Issuing a certificate ends every ClientIdentifier of the serial at once, so no second order can
     * issue another identity for the same Mac from a value handed out earlier. Requests of other serials
     * and of other organizations are untouched.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @param serialNumber   the Mac's serial number
     * @param usedAt         the time of issuance
     * @return how many requests were marked
     */
    @Modifying
    @Query("UPDATE DeviceEnrollmentRequest r SET r.usedAt = :usedAt, r.updatedAt = :usedAt "
            + "WHERE r.organizationId = :organizationId AND r.serialNumber = :serialNumber AND r.usedAt IS NULL")
    int markUsedBySerial(@Param("organizationId") UUID organizationId, @Param("serialNumber") String serialNumber,
                         @Param("usedAt") Instant usedAt);

    /**
     * Purpose:
     * Lists the live first-enrollment requests of a Mac's serial in the organization, latest expiry first.
     *
     * Bigger picture:
     * A Mac that enrolls again while a request is live gets that request's ClientIdentifier back, so a
     * replayed enroll never cancels an enrollment in progress. Renewal requests are left out: they are
     * handed to the Mac only inside the renewal profile, never through enroll.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @param serialNumber   the Mac's serial number
     * @param now            the current time; a request expiring at or before it is not live
     * @return the unused, unexpired requests without a renewed enrollment, latest expiry first
     */
    @Query("SELECT r FROM DeviceEnrollmentRequest r WHERE r.organizationId = :organizationId "
            + "AND r.serialNumber = :serialNumber AND r.renewsEnrollmentId IS NULL AND r.usedAt IS NULL "
            + "AND r.expiresAt > :now ORDER BY r.expiresAt DESC, r.id ASC")
    List<DeviceEnrollmentRequest> findLiveEnrollRequests(@Param("organizationId") UUID organizationId,
                                                         @Param("serialNumber") String serialNumber,
                                                         @Param("now") Instant now);
}
