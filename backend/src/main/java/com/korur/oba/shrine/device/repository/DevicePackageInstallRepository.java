package com.korur.oba.shrine.device.repository;

// 1. Framework-level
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
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;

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
     * Tells whether the Mac of the organization was already sent the current file of a package under its
     * ACTIVE enrollment or any enrollment that enrollment renews, however many renewals back.
     *
     * Bigger picture:
     * The rollout asks this under the device-row lock, right before it queues, so a second run that listed
     * the same Mac never queues the same file twice. It counts a Mac as sent by the same rule as
     * {@link #findMacsMissingPackage}. A renewal moves only open commands, so an answered install stays on
     * the enrollment it was sent under; the recursive renewal_chain walks renews_enrollment_id back from the
     * ACTIVE enrollment and stops at the enrollment that started the chain, so a Mac that enrolled anew after
     * a wipe counts as never sent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param deviceId       the device ID
     * @param packageId      the device package ID
     * @param organizationId the organization of the request
     * @param packageSha256  the SHA-256 of the package's current file
     * @return true when the Mac's row names the current file and a command of its current renewal chain
     */
    @Query(value = """
            WITH RECURSIVE renewal_chain AS (
                SELECT e.id, e.renews_enrollment_id
                FROM shrine.device_enrollments e
                WHERE e.device_id = :deviceId AND e.organization_id = :organizationId AND e.status = 'ACTIVE'
                UNION
                SELECT r.id, r.renews_enrollment_id
                FROM shrine.device_enrollments r
                JOIN renewal_chain rc ON r.id = rc.renews_enrollment_id
            )
            SELECT EXISTS (
                SELECT 1
                FROM shrine.device_package_installs i
                JOIN shrine.device_commands c ON c.id = i.last_command_id AND c.organization_id = i.organization_id
                JOIN renewal_chain rc ON rc.id = c.enrollment_id
                WHERE i.device_id = :deviceId AND i.package_id = :packageId AND i.organization_id = :organizationId
                  AND i.package_sha256 = :packageSha256
            )
            """, nativeQuery = true)
    boolean existsSentToCurrentEnrollment(@Param("deviceId") UUID deviceId, @Param("packageId") UUID packageId,
            @Param("organizationId") UUID organizationId, @Param("packageSha256") String packageSha256);

    /**
     * Purpose:
     * Lists, across every organization, the live Macs with an ACTIVE enrollment that were never sent the
     * organization's current file of a package, oldest enrollment first.
     *
     * Bigger picture:
     * A Mac counts as sent when its row for the package names the current SHA-256 and a command of its
     * ACTIVE enrollment or of any enrollment in the renewal chain behind it, so a wiped Mac that enrolled
     * again is sent the package again, and an offline Mac whose command still waits takes no place in the
     * batch. The recursive renewal_chain pairs each ACTIVE enrollment with every enrollment it renews,
     * however many renewals back. A failed install is not retried here; its command row keeps Apple's error.
     * The limit bounds one run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param identifier the bundle identifier of the package's app
     * @param limit      the most Macs to return
     * @return the Macs with the package each still needs
     */
    @Query(value = """
            WITH RECURSIVE renewal_chain AS (
                SELECT e.id AS active_enrollment_id, e.id AS enrollment_id, e.renews_enrollment_id
                FROM shrine.device_enrollments e
                WHERE e.status = 'ACTIVE'
                UNION
                SELECT rc.active_enrollment_id, r.id, r.renews_enrollment_id
                FROM shrine.device_enrollments r
                JOIN renewal_chain rc ON r.id = rc.renews_enrollment_id
            )
            SELECT e.organization_id AS organizationId, e.device_id AS deviceId, p.id AS packageId
            FROM shrine.device_enrollments e
            JOIN shrine.device_packages p ON p.organization_id = e.organization_id AND p.identifier = :identifier
            JOIN shrine.devices d ON d.id = e.device_id AND d.organization_id = e.organization_id
            WHERE e.status = 'ACTIVE'
              AND d.deleted = false
              AND NOT EXISTS (
                  SELECT 1
                  FROM shrine.device_package_installs i
                  JOIN shrine.device_commands c ON c.id = i.last_command_id
                  JOIN renewal_chain rc ON rc.enrollment_id = c.enrollment_id AND rc.active_enrollment_id = e.id
                  WHERE i.device_id = e.device_id AND i.package_id = p.id
                    AND i.organization_id = e.organization_id AND i.package_sha256 = p.package_sha256
              )
            ORDER BY e.enrolled_at ASC, e.id ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<DevicePackageTargetProjection> findMacsMissingPackage(@Param("identifier") String identifier,
            @Param("limit") int limit);
}
