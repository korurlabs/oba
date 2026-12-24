package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;

/**
 * Purpose:
 * Reads and writes the management identities of an organization's Macs.
 *
 * Bigger picture:
 * Reads on behalf of an organization are scoped by it, so another organization's enrollment reads as
 * missing. The one exception is the lookup by certificate fingerprint: a signed message names its
 * enrollment only through the certificate, before the organization is known, and the fingerprint is
 * unique across all organizations.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@Repository
public interface DeviceEnrollmentRepository
        extends JpaRepository<DeviceEnrollment, UUID>, JpaSpecificationExecutor<DeviceEnrollment> {

    /**
     * Purpose:
     * Finds an enrollment of the organization by its ID.
     *
     * Bigger picture:
     * An enrollment of another organization reads as missing, so its id reveals nothing to another
     * tenant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id             the enrollment ID
     * @param organizationId the organization of the request
     * @return the enrollment, empty when the organization has no enrollment with that ID
     */
    Optional<DeviceEnrollment> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Tells whether an enrollment of the organization is in one of the statuses, without loading it.
     *
     * Bigger picture:
     * Called before a check-in takes the device-row lock, only to decide whether it needs the baseline lock
     * first. It loads no entity, so the read of the enrollment under the device-row lock is the first one of
     * the transaction and sees what a parallel message committed meanwhile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param id             the enrollment ID
     * @param organizationId the organization of the request
     * @param statuses       the statuses that count
     * @return true when the organization has an enrollment with that ID in one of the statuses
     */
    boolean existsByIdAndOrganizationIdAndStatusIn(UUID id, UUID organizationId,
            Collection<DeviceEnrollmentStatus> statuses);

    /**
     * Purpose:
     * Finds the enrollment a certificate belongs to by the certificate's SHA-256 fingerprint.
     *
     * Bigger picture:
     * Selects the enrollment of a signed message from the Mac. A certificate with no enrollment row
     * finds nothing, so a certificate that was never issued to a Mac is refused even when it chains to
     * the device CA.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param identityCertificateSha256 the fingerprint in lowercase hex
     * @return the enrollment, empty when no enrollment has that certificate
     */
    Optional<DeviceEnrollment> findByIdentityCertificateSha256(String identityCertificateSha256);

    /**
     * Purpose:
     * Finds the enrollment of a device of the organization that has the status.
     *
     * Bigger picture:
     * Called with ACTIVE, it finds the one enrollment new commands go to; the database allows at most
     * one ACTIVE enrollment per device, so the answer is never ambiguous.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param deviceId       the device ID
     * @param organizationId the organization of the request
     * @param status         the status to find, ACTIVE
     * @return the enrollment, empty when the device has none with that status in the organization
     */
    Optional<DeviceEnrollment> findByDeviceIdAndOrganizationIdAndStatus(UUID deviceId, UUID organizationId,
            DeviceEnrollmentStatus status);

    /**
     * Purpose:
     * Lists the organization's enrollments that have the status, in device order.
     *
     * Bigger picture:
     * Called with ACTIVE when the device baseline changes, to reach every Mac Ulak manages. The device order
     * keeps the device-row locks a baseline change takes in one order, so two changes never deadlock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization
     * @param status         the status to find, ACTIVE
     * @return the enrollments, by device ID ascending; empty when the organization has none
     */
    List<DeviceEnrollment> findByOrganizationIdAndStatusOrderByDeviceIdAsc(UUID organizationId,
            DeviceEnrollmentStatus status);

    /**
     * Purpose:
     * Tells whether the organization has an enrollment in one of the statuses.
     *
     * Bigger picture:
     * Called with PENDING, AUTHENTICATED and ACTIVE before the organization's Apple connection is
     * deleted: those enrollments rely on the connection's device CA and escrow key, so deleting it
     * would strand every such Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @param statuses       the statuses that count
     * @return true when at least one enrollment of the organization has one of the statuses
     */
    boolean existsByOrganizationIdAndStatusIn(UUID organizationId, Collection<DeviceEnrollmentStatus> statuses);

    /**
     * Purpose:
     * Tells whether a Mac other than the given device has an enrollment of the organization in the status.
     *
     * Bigger picture:
     * Called with ACTIVE when a Mac is promoted, under the baseline lock: a baseline change regenerates the
     * stored payloads only while some Mac is ACTIVE, so without another one they may be outdated. The device
     * is excluded rather than the enrollment, because a renewal's ended enrollment belongs to the same Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization
     * @param status         the status to find, ACTIVE
     * @param deviceId       the device to leave out
     * @return true when another Mac of the organization has an enrollment in the status
     */
    boolean existsByOrganizationIdAndStatusAndDeviceIdNot(UUID organizationId, DeviceEnrollmentStatus status,
            UUID deviceId);

    /**
     * Purpose:
     * Clears the push token of an enrollment of the organization, but only while it still holds the token
     * Apple refused.
     *
     * Bigger picture:
     * The comparison runs in the update itself, so a TokenUpdate that stored a fresh token after the push
     * left is never wiped by the late answer to the old one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id             the enrollment ID
     * @param organizationId the organization that manages the Mac
     * @param pushToken      the token Apple refused
     * @return 1 when the token was cleared, 0 when the enrollment holds another token or none
     */
    @Modifying
    @Query("UPDATE DeviceEnrollment e SET e.pushToken = NULL "
            + "WHERE e.id = :id AND e.organizationId = :organizationId AND e.pushToken = :pushToken")
    int clearPushToken(@Param("id") UUID id, @Param("organizationId") UUID organizationId,
            @Param("pushToken") String pushToken);

    /**
     * Purpose:
     * Lists the ACTIVE enrollments due for an inventory command, newest enrollment first.
     *
     * Bigger picture:
     * An enrollment is due when it has no command of the type queued after the cut-off and none still
     * open, so a new enrollment is due at once and an offline Mac, whose command still waits, never
     * takes a place in the batch. The limit bounds one run; a Mac left out is due again in the next.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param active       the ACTIVE status
     * @param requestType  the inventory command that sets the rhythm
     * @param askedBefore  the cut-off: a command queued after it counts as recent
     * @param openStatuses the statuses of a command still waiting for the Mac
     * @param limit        the most enrollments to return
     * @return the due enrollments of every organization
     */
    @Query("""
            SELECT e FROM DeviceEnrollment e
            WHERE e.status = :active
              AND NOT EXISTS (SELECT c.id FROM DeviceCommand c
                              WHERE c.enrollmentId = e.id AND c.requestType = :requestType
                                AND (c.createdAt > :askedBefore OR c.status IN :openStatuses))
            ORDER BY e.enrolledAt DESC, e.id ASC
            """)
    List<DeviceEnrollment> findDueForInventory(@Param("active") DeviceEnrollmentStatus active,
            @Param("requestType") DeviceCommandRequestType requestType, @Param("askedBefore") Instant askedBefore,
            @Param("openStatuses") Collection<DeviceCommandStatus> openStatuses, Limit limit);

    /**
     * Purpose:
     * Lists the enrollments of a device of the organization that have one of the statuses.
     *
     * Bigger picture:
     * Called with PENDING and AUTHENTICATED when the Mac's management ends, so every enrollment that
     * never became ACTIVE is voided and nothing promotes afterwards.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param deviceId       the device ID
     * @param organizationId the organization of the device
     * @param statuses       the statuses to find
     * @return the enrollments, empty when there are none
     */
    List<DeviceEnrollment> findByDeviceIdAndOrganizationIdAndStatusIn(UUID deviceId, UUID organizationId,
            Collection<DeviceEnrollmentStatus> statuses);

    /**
     * Purpose:
     * Lists the ACTIVE enrollments of every organization whose certificate ends before a time and that
     * no renewal is replacing.
     *
     * Bigger picture:
     * A renewal is under way while a newer enrollment that renews this one is PENDING or AUTHENTICATED;
     * that one becomes ACTIVE on its first signed message. Without one, the Mac drops out of management
     * when its certificate ends, so the daily run raises a ticket. It runs for all organizations at once,
     * and each row carries its own organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param activeStatus     ACTIVE, the status of an enrollment in use
     * @param renewingStatuses PENDING and AUTHENTICATED, the statuses of a renewal under way
     * @param endsBefore       the end of the window; a certificate ending at or after it is not listed
     * @return the enrollments, soonest end first
     */
    @Query("SELECT e FROM DeviceEnrollment e WHERE e.status = :activeStatus "
            + "AND e.identityCertificateNotAfter < :endsBefore "
            + "AND NOT EXISTS (SELECT n.id FROM DeviceEnrollment n WHERE n.renewsEnrollmentId = e.id "
            + "AND n.organizationId = e.organizationId AND n.status IN :renewingStatuses) "
            + "ORDER BY e.identityCertificateNotAfter ASC, e.id ASC")
    List<DeviceEnrollment> findEndingWithoutRenewal(@Param("activeStatus") DeviceEnrollmentStatus activeStatus,
                                                    @Param("renewingStatuses")
                                                    Collection<DeviceEnrollmentStatus> renewingStatuses,
                                                    @Param("endsBefore") Instant endsBefore);

    /**
     * Purpose:
     * Counts the organization's enrollments ended with the reason since a time; FORCED deactivations
     * count against the retirement budget.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId     the organization of the request
     * @param deactivationReason FORCED
     * @param since              the start of the budget window, inclusive
     * @return the number of enrollments
     */
    long countByOrganizationIdAndDeactivationReasonAndDeactivatedAtGreaterThanEqual(UUID organizationId,
            DeviceDeactivationReason deactivationReason, Instant since);
}
