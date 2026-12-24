package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.repository.SoftDeleteRepository;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;

/**
 * Purpose:
 * Reads and writes the managed Macs of an organization.
 *
 * Bigger picture:
 * Every read is scoped by organization, and the soft delete mapping of the entity leaves deleted
 * devices out, so another organization's or a deleted device reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-24
 */
@Repository
public interface DeviceRepository
        extends SoftDeleteRepository<Device, UUID>, JpaSpecificationExecutor<Device> {

    /**
     * Purpose:
     * Finds a live device of the organization by its ID.
     *
     * Bigger picture:
     * Used by every single read, so a device of another organization reads as missing and its id
     * reveals nothing to another tenant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param id             the device ID
     * @param organizationId the organization of the request
     * @return the device, empty when the organization has no live device with that ID
     */
    Optional<Device> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds the live devices of the organization among the given IDs.
     *
     * Bigger picture:
     * Used by the open findings of a page of the device list, so an ID of another organization or of a deleted
     * device is left out and reveals nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the request
     * @param ids            the device IDs
     * @return the live devices of the organization among the IDs, in no set order
     */
    List<Device> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    /**
     * Purpose:
     * Finds the live devices of the organization among the given serial numbers.
     *
     * Bigger picture:
     * Used by Cloudflare's posture check, so a serial number of another organization or of a deleted device
     * matches nothing and never scores.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the Cloudflare connection
     * @param serialNumbers  the serial numbers
     * @return the live devices of the organization among the serial numbers, in no set order
     */
    List<Device> findByOrganizationIdAndSerialNumberIn(UUID organizationId, Collection<String> serialNumbers);

    /**
     * Purpose:
     * Lists the organization's live Macs in one status, by serial number.
     *
     * Bigger picture:
     * The compliance inventory reads the enrolled Macs of an organization in one query per sync, and
     * the fixed order keeps its runs comparable.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @param status         the status to list
     * @return the live Macs in that status, ordered by serial number
     */
    List<Device> findByOrganizationIdAndStatusOrderBySerialNumberAsc(UUID organizationId, DeviceStatus status);

    /**
     * Purpose:
     * Tells whether the organization has ever had a device, deleted ones included.
     *
     * Bigger picture:
     * Native on purpose, so the soft delete mapping does not hide deleted rows: an organization whose
     * last Mac was deleted still syncs its Macs into the compliance inventory, where the deleted Mac
     * then shows as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @return true when any device row of the organization exists
     */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM shrine.devices WHERE organization_id = :organizationId)",
            nativeQuery = true)
    boolean existsAnyDeviceIncludingDeleted(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Lists every organization that has ever had a device, deleted ones included.
     *
     * Bigger picture:
     * The daily compliance sync of Macs runs for exactly these organizations; native for the same
     * reason as {@link #existsAnyDeviceIncludingDeleted}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the organization IDs, each once
     */
    @Query(value = "SELECT DISTINCT organization_id FROM shrine.devices", nativeQuery = true)
    List<UUID> findOrganizationIdsWithAnyDeviceIncludingDeleted();

    /**
     * Purpose:
     * Finds a live device of the organization by its ID and locks its row until the transaction ends.
     *
     * Bigger picture:
     * Every change to a device, its enrollments or its command queue takes this lock first, so two
     * changes to one Mac run one after the other and each sees what the other wrote. A device deleted
     * while the caller waited for the lock reads as empty, because PostgreSQL checks the soft-delete
     * restriction again on the locked row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param id             the device ID
     * @param organizationId the organization of the request
     * @return the locked device, empty when the organization has no live device with that ID
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Device d WHERE d.id = :id AND d.organizationId = :organizationId")
    Optional<Device> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
            @Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Finds the live device of the organization with a serial number and locks its row until the
     * transaction ends.
     *
     * Bigger picture:
     * The Apple Business sync writes the device's list fields under this lock, so its write and a
     * check-in of the same Mac run one after the other and neither puts back what the other changed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @param serialNumber   the Mac's serial number
     * @return the locked device, empty when the organization has no live device with that serial
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Device d WHERE d.organizationId = :organizationId AND d.serialNumber = :serialNumber")
    Optional<Device> findByOrganizationIdAndSerialNumberForUpdate(@Param("organizationId") UUID organizationId,
            @Param("serialNumber") String serialNumber);

    /**
     * Purpose:
     * Lists the serial numbers of the organization's Macs that Apple Business lists and that do not hold
     * the given enrollment profile, those without a failed assignment first, then the oldest first.
     *
     * Bigger picture:
     * The sync assigns the profile to these in batches; a Mac Apple refused keeps its place behind the new
     * ones, so a Mac that keeps failing never holds up the others.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @param profileUuid    the connection's enrollment profile, or an empty text before one is defined
     * @param pageable       the batch size
     * @return the serial numbers, at most one page
     */
    @Query("SELECT d.serialNumber FROM Device d WHERE d.organizationId = :organizationId "
            + "AND d.abmAssignedAt IS NOT NULL AND d.abmRemovedAt IS NULL "
            + "AND (d.abmProfileUuid IS NULL OR d.abmProfileUuid <> :profileUuid) "
            + "ORDER BY CASE WHEN d.abmProfileError IS NULL THEN 0 ELSE 1 END, d.createdAt, d.id")
    List<String> findSerialNumbersAwaitingProfile(@Param("organizationId") UUID organizationId,
            @Param("profileUuid") String profileUuid, Pageable pageable);

    /**
     * Purpose:
     * Lists the serial numbers of the organization's Macs that Apple Business lists as assigned and not
     * removed, but that the device list has not named since the given time, the oldest first.
     *
     * Bigger picture:
     * A full read of the device list reports no removals. Once it completes, the Macs it did not name were
     * removed from the MDM server meanwhile, and the sync marks them removed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @param listedSince    when the full read started
     * @return the serial numbers
     */
    @Query("SELECT d.serialNumber FROM Device d WHERE d.organizationId = :organizationId "
            + "AND d.abmAssignedAt IS NOT NULL AND d.abmRemovedAt IS NULL "
            + "AND (d.abmListedAt IS NULL OR d.abmListedAt < :listedSince) "
            + "ORDER BY d.createdAt, d.id")
    List<String> findSerialNumbersNotListedSince(@Param("organizationId") UUID organizationId,
            @Param("listedSince") Instant listedSince);
}
