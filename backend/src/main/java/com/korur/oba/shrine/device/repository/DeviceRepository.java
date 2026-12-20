package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.repository.SoftDeleteRepository;
import com.korur.oba.shrine.device.entity.Device;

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
 * @updated 2026-12-19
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
     * Finds the live device of an organization by its serial number.
     *
     * Bigger picture:
     * A serial is held by one live device per organization (partial unique index); a soft deleted
     * device frees it, so a Mac that comes back after deletion gets a new row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @param serialNumber   the Mac's serial number
     * @return the live device, empty when the organization has none with the serial
     */
    Optional<Device> findByOrganizationIdAndSerialNumberAndDeletedFalse(UUID organizationId, String serialNumber);
}
