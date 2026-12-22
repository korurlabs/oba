package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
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
 * @updated 2026-12-22
 */
@Repository
public interface ComplianceDevicePostureSnapshotRepository extends JpaRepository<ComplianceDevicePostureSnapshot, UUID>,
        JpaSpecificationExecutor<ComplianceDevicePostureSnapshot> {
}
