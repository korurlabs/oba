package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceBaseline;

/**
 * Purpose:
 * Reads and writes the device baselines in shrine.device_baselines.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface DeviceBaselineRepository extends JpaRepository<DeviceBaseline, UUID>,
        JpaSpecificationExecutor<DeviceBaseline> {

    /**
     * Purpose:
     * Finds the baseline the organization set.
     *
     * Bigger picture:
     * The unique key on the organization keeps it to one row.
     *
     * @param organizationId the organization
     * @return the baseline, empty when the organization runs on the defaults
     */
    Optional<DeviceBaseline> findByOrganizationId(UUID organizationId);
}
