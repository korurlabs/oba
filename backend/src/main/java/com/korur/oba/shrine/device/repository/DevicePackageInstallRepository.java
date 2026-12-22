package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DevicePackageTarget;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;

/**
 * Purpose:
 * Reads and writes the last install of each device package on each Mac of the organization. Reads are
 * scoped by the organization, so another organization's row reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Repository
public interface DevicePackageInstallRepository
        extends JpaRepository<DevicePackageInstall, UUID>, JpaSpecificationExecutor<DevicePackageInstall> {

    /**
     * Purpose:
     * Finds the row of a package on a device of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param deviceId       the device ID
     * @param packageId      the device package ID
     * @param organizationId the organization of the request
     * @return the row; empty when the package was never queued for the device
     */
    Optional<DevicePackageInstall> findByDeviceIdAndPackageIdAndOrganizationId(UUID deviceId, UUID packageId,
            UUID organizationId);

    /**
     * Purpose:
     * Lists, across every organization, the live Macs with an ACTIVE enrollment that were never sent the
     * organization's current file of a package, oldest enrollment first.
     *
     * Bigger picture:
     * A Mac counts as sent when its row for the package names the current SHA-256 and a command of its
     * ACTIVE enrollment or of the enrollment it renews, so a wiped Mac that enrolled again is sent the
     * package again, and an offline Mac whose command still waits takes no place in the batch. A failed
     * install is not retried here; its command row keeps Apple's error. The limit bounds one run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param active     the ACTIVE enrollment status
     * @param identifier the bundle identifier of the package's app
     * @param limit      the most Macs to return
     * @return the Macs with the package each still needs
     */
    @Query("""
            SELECT new com.korur.oba.shrine.device.dto.DevicePackageTarget(e.organizationId, e.deviceId, p.id)
            FROM DeviceEnrollment e, DevicePackage p
            WHERE e.status = :active
              AND p.organizationId = e.organizationId
              AND p.identifier = :identifier
              AND EXISTS (SELECT d.id FROM Device d
                          WHERE d.id = e.deviceId AND d.organizationId = e.organizationId AND d.deleted = false)
              AND NOT EXISTS (SELECT i.id FROM DevicePackageInstall i, DeviceCommand c
                              WHERE i.deviceId = e.deviceId AND i.packageId = p.id
                                AND i.organizationId = e.organizationId AND i.packageSha256 = p.packageSha256
                                AND c.id = i.lastCommandId
                                AND (c.enrollmentId = e.id OR c.enrollmentId = e.renewsEnrollmentId))
            ORDER BY e.enrolledAt ASC, e.id ASC
            """)
    List<DevicePackageTarget> findMacsMissingPackage(@Param("active") DeviceEnrollmentStatus active,
            @Param("identifier") String identifier, Limit limit);
}
