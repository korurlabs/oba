package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.constant.DevicePackageQueryConstant;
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
 * @updated 2026-12-24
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
     * Lists, across every organization, each required app an enrolled Mac still misses, oldest enrollment
     * first.
     *
     * Bigger picture:
     * The rule is {@link DevicePackageQueryConstant#MISSING_REQUIRED_APPS}, with its landed version rule: a
     * listed version counts when it equals the registered one, or when both are numeric dot-separated versions
     * and the listed one is the same or newer, so an app that updates itself is not downgraded. The limit
     * bounds one run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param retryBefore         an install answered before this time is sent again when it failed or the
     *                            app is not listed in the registered version or a newer one, by the landed
     *                            version rule
     * @param landingGraceSeconds an app list collected within this many seconds after the Mac acknowledged
     *                            the install is ignored, as the Mac answers before the install finishes
     * @param limit               the most installs to return
     * @return the Macs with the package each still needs
     */
    @Query(value = DevicePackageQueryConstant.MISSING_REQUIRED_APPS
            + " ORDER BY e.enrolled_at ASC, e.id ASC, p.id ASC LIMIT :limit", nativeQuery = true)
    List<DevicePackageTargetProjection> findMacsMissingRequiredApps(@Param("retryBefore") Instant retryBefore,
            @Param("landingGraceSeconds") long landingGraceSeconds, @Param("limit") int limit);

    /**
     * Purpose:
     * Reads whether one Mac of the organization still misses one required app, by the same rule as
     * {@link #findMacsMissingRequiredApps}.
     *
     * Bigger picture:
     * The rollout asks this under the device-row lock, right before it queues, so a second run that listed
     * the same Mac never queues the same file twice, and an app no longer required since then is not sent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId      the organization that manages the Mac
     * @param deviceId            the device ID
     * @param packageId           the device package ID
     * @param retryBefore         an install answered before this time is sent again when it failed or the
     *                            app is not listed in the registered version or a newer one, by the landed
     *                            version rule
     * @param landingGraceSeconds an app list collected within this many seconds after the Mac acknowledged
     *                            the install is ignored, as the Mac answers before the install finishes
     * @return the Mac with the package; empty when the Mac needs nothing
     */
    @Query(value = DevicePackageQueryConstant.MISSING_REQUIRED_APPS
            + " AND e.organization_id = :organizationId AND e.device_id = :deviceId AND p.id = :packageId",
            nativeQuery = true)
    Optional<DevicePackageTargetProjection> findMissingRequiredApp(@Param("organizationId") UUID organizationId,
            @Param("deviceId") UUID deviceId, @Param("packageId") UUID packageId,
            @Param("retryBefore") Instant retryBefore, @Param("landingGraceSeconds") long landingGraceSeconds);
}
