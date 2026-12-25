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
import com.korur.oba.shrine.device.constant.DeviceLoginProfileQueryConstant;
import com.korur.oba.shrine.device.dto.projection.DeviceAppListTargetProjection;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.entity.DeviceLoginProfile;

/**
 * Purpose:
 * Reads and writes the login profile last sent to each Mac.
 *
 * Bigger picture:
 * The rule for which Macs need a profile is {@link DeviceLoginProfileQueryConstant#MISSING_LOGIN_PROFILES}; the
 * list of a run and the check of one Mac both use it, so they never disagree.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Repository
public interface DeviceLoginProfileRepository extends JpaRepository<DeviceLoginProfile, UUID>,
        JpaSpecificationExecutor<DeviceLoginProfile> {

    /**
     * Purpose:
     * Finds the row of a Mac of the organization.
     *
     * Bigger picture:
     * Scoped by the organization, so a device id of another organization finds nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param deviceId       the device ID
     * @param organizationId the organization that manages the Mac
     * @return the row; empty when no login profile was ever asked for
     */
    Optional<DeviceLoginProfile> findByDeviceIdAndOrganizationId(UUID deviceId, UUID organizationId);

    /**
     * Purpose:
     * Lists, across every organization, the Macs that still need a login profile, oldest enrollment first.
     *
     * Bigger picture:
     * The delivery run reads this list without a lock, then claims each Mac on its own, where the rule is asked
     * again under the device lock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param appIdentifier   the lowercase bundle identifier of the login app
     * @param requestedAfter  a Mac asked for after this time is left out
     * @param retryBefore     a profile that failed before this time is sent again
     * @param limit           the most Macs to return
     * @return the Macs with what their profile is built from
     */
    @Query(value = DeviceLoginProfileQueryConstant.MISSING_LOGIN_PROFILES
            + " ORDER BY e.enrolled_at ASC, e.id ASC LIMIT :limit", nativeQuery = true)
    List<DeviceLoginProfileTargetProjection> findMacsMissingLoginProfile(
            @Param("appIdentifier") String appIdentifier,
            @Param("requestedAfter") Instant requestedAfter, @Param("retryBefore") Instant retryBefore,
            @Param("limit") int limit);

    /**
     * Purpose:
     * Reads whether one Mac still needs a login profile, asked under its device-row lock.
     *
     * Bigger picture:
     * A claim or a change of the settings since the Mac was listed is visible here, so a Mac is never claimed
     * twice.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param organizationId  the organization that manages the Mac
     * @param deviceId        the device ID
     * @param appIdentifier   the lowercase bundle identifier of the login app
     * @param requestedAfter  a Mac asked for after this time is left out
     * @param retryBefore     a profile that failed before this time is sent again
     * @return the Mac; empty when it needs nothing
     */
    @Query(value = DeviceLoginProfileQueryConstant.MISSING_LOGIN_PROFILES
            + " AND e.organization_id = :organizationId AND e.device_id = :deviceId", nativeQuery = true)
    Optional<DeviceLoginProfileTargetProjection> findMacMissingLoginProfile(
            @Param("organizationId") UUID organizationId, @Param("deviceId") UUID deviceId,
            @Param("appIdentifier") String appIdentifier,
            @Param("requestedAfter") Instant requestedAfter, @Param("retryBefore") Instant retryBefore);

    /**
     * Purpose:
     * Lists, across every organization, the ENROLLED Macs that accepted the login app and have not listed it since.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param appIdentifier   the lowercase bundle identifier of the login app
     * @param installedAfter  a Mac that accepted the app before this time is left out
     * @param installedBefore a Mac that accepted the app after this time is left out
     * @param askedAfter      a Mac asked for its apps after this time is left out
     * @param limit           the most Macs to return
     * @return the Macs, those never asked since they accepted the app first, then those asked longest ago
     */
    @Query(value = DeviceLoginProfileQueryConstant.MACS_TO_ASK_FOR_THEIR_APPS, nativeQuery = true)
    List<DeviceAppListTargetProjection> findMacsToAskForTheirApps(
            @Param("appIdentifier") String appIdentifier, @Param("installedAfter") Instant installedAfter,
            @Param("installedBefore") Instant installedBefore, @Param("askedAfter") Instant askedAfter,
            @Param("limit") int limit);
}
