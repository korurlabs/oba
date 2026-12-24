package com.korur.oba.apps.kazan.compliance.repository;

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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDevicePostureSnapshot;

/**
 * Purpose:
 * Stores the device posture snapshots that DEVICE_POSTURE evidence cites.
 *
 * Bigger picture:
 * Snapshots are only inserted; evidence reads them through its source column.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ComplianceDevicePostureSnapshotRepository extends JpaRepository<ComplianceDevicePostureSnapshot, UUID>,
        JpaSpecificationExecutor<ComplianceDevicePostureSnapshot> {

    /**
     * Purpose:
     * Finds the latest posture snapshot of each of the organization's devices among the given ids.
     *
     * Bigger picture:
     * Only the latest check tells how a Mac does now, so an older snapshot never counts. Two snapshots of one device
     * with the same check time are both returned, and the caller weighs them together. The organization bounds the
     * outer query and the subquery, so a snapshot of another organization never counts. Cloudflare repeats this read
     * for every access decision, so it relies on the index on (organization_id, device_id, checked_at): the outer
     * filter reads only the requested devices' snapshots, and each correlated MAX is read from the end of one
     * device's range instead of from all snapshots of the organization. A grouped subquery joined back on the device
     * and its latest check time would need a tuple IN or a FROM subquery, which plain JPQL does not have.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the devices
     * @param deviceIds      the shrine device ids
     * @return the latest snapshot of each device that has one, in no set order
     */
    @Query("SELECT s FROM ComplianceDevicePostureSnapshot s WHERE s.organizationId = :organizationId "
            + "AND s.deviceId IN :deviceIds AND s.checkedAt = (SELECT MAX(l.checkedAt) "
            + "FROM ComplianceDevicePostureSnapshot l WHERE l.organizationId = :organizationId "
            + "AND l.deviceId = s.deviceId)")
    List<ComplianceDevicePostureSnapshot> findLatestByDeviceIds(@Param("organizationId") UUID organizationId,
            @Param("deviceIds") Collection<UUID> deviceIds);
}
