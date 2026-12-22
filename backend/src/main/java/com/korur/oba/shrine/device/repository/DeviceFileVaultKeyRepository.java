package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;

/**
 * Purpose:
 * Reads and writes the FileVault recovery keys the organization's Macs escrowed. Reads are scoped by
 * the organization, so another organization's key reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Repository
public interface DeviceFileVaultKeyRepository
        extends JpaRepository<DeviceFileVaultKey, UUID>, JpaSpecificationExecutor<DeviceFileVaultKey> {

    /**
     * Purpose:
     * Finds the current escrowed key of a device of the organization.
     *
     * Bigger picture:
     * The current key is the one no newer key replaced; a partial unique index keeps it to one per
     * device.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param deviceId       the device ID
     * @param organizationId the organization of the request
     * @return the current key; empty when the device has none in the organization
     */
    Optional<DeviceFileVaultKey> findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(UUID deviceId,
            UUID organizationId);

    /**
     * Purpose:
     * Finds the keys of a device of the organization that a newer key replaced.
     *
     * Bigger picture:
     * A Mac may still report a key it had before a rotation; comparing with these keeps such a late
     * report from becoming the current key again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param deviceId       the device ID
     * @param organizationId the organization of the request
     * @return the superseded keys; empty when the device has none in the organization
     */
    List<DeviceFileVaultKey> findByDeviceIdAndOrganizationIdAndSupersededAtIsNotNull(UUID deviceId,
            UUID organizationId);

    /**
     * Purpose:
     * Finds which of the given devices of the organization have a current key that still unlocks the disk
     * as far as Ulak can tell.
     *
     * Bigger picture:
     * A Mac whose FileVault is on without such a key was encrypted before Ulak could escrow it, so nobody can
     * unlock its disk through Ulak. A Mac enrolled anew without being retired keeps its device row, so the key
     * it escrowed before may be from a disk that was wiped since. A current key counts only when it was
     * escrowed after the Mac's latest enrollment chain began. That chain starts from the device's latest
     * enrollment that ever became ACTIVE (the greatest enrolled_at, whatever its status now), and the recursive
     * renewal_chain walks renews_enrollment_id back to the enrollment that started it, so a renewed identity
     * keeps its key and a fresh enrollment does not. A Mac that checked out keeps the key escrowed under its
     * last enrollment, so a reveal still works after it left management, but never regains a key a fresh
     * enrollment already made stale. A Mac that never enrolled keeps its key. The device list judges a page of
     * Macs and the device page one Mac, each in one query; the device rules, the key reveal and the escrow
     * itself judge a key by this same query, and the keys themselves are not read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @param deviceIds      the devices to judge; never empty
     * @return the device IDs whose current key counts; a device of another organization is never in it
     */
    @Query(value = """
            WITH RECURSIVE latest_enrollment AS (
                SELECT DISTINCT ON (e.device_id) e.device_id, e.id, e.renews_enrollment_id, e.enrolled_at
                FROM shrine.device_enrollments e
                WHERE e.organization_id = :organizationId AND e.device_id IN (:deviceIds)
                  AND e.enrolled_at IS NOT NULL
                ORDER BY e.device_id, e.enrolled_at DESC
            ),
            renewal_chain AS (
                SELECT le.device_id, le.id, le.renews_enrollment_id, le.enrolled_at
                FROM latest_enrollment le
                UNION
                SELECT rc.device_id, r.id, r.renews_enrollment_id, r.enrolled_at
                FROM shrine.device_enrollments r
                JOIN renewal_chain rc ON r.id = rc.renews_enrollment_id
            )
            SELECT k.device_id
            FROM shrine.device_filevault_keys k
            WHERE k.organization_id = :organizationId AND k.device_id IN (:deviceIds) AND k.superseded_at IS NULL
              AND NOT EXISTS (
                  SELECT 1
                  FROM renewal_chain rc
                  WHERE rc.device_id = k.device_id AND rc.renews_enrollment_id IS NULL
                    AND rc.enrolled_at > k.escrowed_at
              )
            """, nativeQuery = true)
    List<UUID> findDevicesWithUsableKey(@Param("organizationId") UUID organizationId,
            @Param("deviceIds") Collection<UUID> deviceIds);
}
