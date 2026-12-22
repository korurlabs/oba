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
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceDeclarationStatus;

/**
 * Purpose:
 * Replaces the declaration statuses of an organization's Macs. Every query is scoped by the
 * organization, so another organization's statuses are never removed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Repository
public interface DeviceDeclarationStatusRepository
        extends JpaRepository<DeviceDeclarationStatus, UUID>, JpaSpecificationExecutor<DeviceDeclarationStatus> {

    /**
     * Purpose:
     * Removes every status a device of the organization reported before, ahead of storing its newer list.
     *
     * Bigger picture:
     * One bulk statement that runs at once, so the newer rows never meet the older ones on the unique key of
     * device and declaration. The caller holds the device-row lock, so two reports of one Mac never
     * interleave their rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param deviceId       the device ID
     * @param organizationId the organization that manages the Mac
     * @return the number of rows removed
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM DeviceDeclarationStatus s WHERE s.deviceId = :deviceId "
            + "AND s.organizationId = :organizationId")
    int deleteByDeviceIdAndOrganizationId(@Param("deviceId") UUID deviceId,
            @Param("organizationId") UUID organizationId);
}
