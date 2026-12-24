package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.enums.DeviceStatus;

/**
 * Purpose:
 * Reads and replaces the installed apps of an organization's Macs. Every query is scoped by the
 * organization, so another organization's apps read as missing and are never removed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@Repository
public interface DeviceInstalledAppRepository
        extends JpaRepository<DeviceInstalledApp, UUID>, JpaSpecificationExecutor<DeviceInstalledApp> {

    /**
     * Purpose:
     * Finds one page of the apps a device of the organization listed in its latest answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param deviceId       the device ID
     * @param organizationId the organization that manages the Mac
     * @param pageable       the page and its order
     * @return the page of apps, empty when the device has listed none in the organization
     */
    Page<DeviceInstalledApp> findByDeviceIdAndOrganizationId(UUID deviceId, UUID organizationId,
            Pageable pageable);

    /**
     * Purpose:
     * Removes every app a device of the organization listed before, ahead of storing its newer answer.
     *
     * Bigger picture:
     * One bulk statement rather than a load and a delete per row, because a Mac lists hundreds of apps. The
     * caller holds the device-row lock, so two answers of one Mac never interleave their rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param deviceId       the device ID
     * @param organizationId the organization that manages the Mac
     * @return the number of rows removed
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM DeviceInstalledApp a WHERE a.deviceId = :deviceId AND a.organizationId = :organizationId")
    int deleteByDeviceIdAndOrganizationId(@Param("deviceId") UUID deviceId,
            @Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Finds every app with one of the given bundle ids that an enrolled, not deleted Mac of the organization
     * listed, in one query.
     *
     * Bigger picture:
     * The device check reads the versions of the apps the CVE feed covers for every Mac at once, never per Mac.
     * A retired or unenrolled Mac keeps its last listed apps, which must not be matched against the feed as if
     * the Mac were still managed, so only the apps of enrolled Macs are read; a soft-deleted Mac is left out by
     * the device's soft delete mapping.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization that manages the Macs
     * @param bundleIds      the bundle ids asked for, not empty
     * @param enrolled       {@link DeviceStatus#ENROLLED}
     * @return the apps of the organization's enrolled Macs with those bundle ids, in no particular order
     */
    @Query("""
            SELECT a FROM DeviceInstalledApp a JOIN Device d ON d.id = a.deviceId
            WHERE a.organizationId = :organizationId AND d.organizationId = :organizationId
              AND d.status = :enrolled AND a.bundleId IN :bundleIds
            """)
    List<DeviceInstalledApp> findAllOfEnrolledDevicesByBundleIdIn(@Param("organizationId") UUID organizationId,
            @Param("bundleIds") Collection<String> bundleIds, @Param("enrolled") DeviceStatus enrolled);

    /**
     * Purpose:
     * Finds every enrolled, not deleted Mac of the organization that has listed at least one app.
     *
     * Bigger picture:
     * A Mac that never answered InstalledApplicationList has no rows, which must not read as "no vulnerable app";
     * this tells the two apart for all Macs in one query. A retired or unenrolled Mac is left out, as in
     * {@link #findAllOfEnrolledDevicesByBundleIdIn}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization that manages the Macs
     * @param enrolled       {@link DeviceStatus#ENROLLED}
     * @return the device IDs, each once, in no particular order
     */
    @Query("""
            SELECT DISTINCT a.deviceId FROM DeviceInstalledApp a JOIN Device d ON d.id = a.deviceId
            WHERE a.organizationId = :organizationId AND d.organizationId = :organizationId
              AND d.status = :enrolled
            """)
    List<UUID> findDistinctEnrolledDeviceIds(@Param("organizationId") UUID organizationId,
            @Param("enrolled") DeviceStatus enrolled);
}
