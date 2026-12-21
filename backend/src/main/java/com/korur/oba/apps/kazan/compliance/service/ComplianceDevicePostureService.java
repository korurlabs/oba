package com.korur.oba.apps.kazan.compliance.service;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;

/**
 * Purpose:
 * Checks every enrolled Mac of an organization against the device rules.
 *
 * Bigger picture:
 * Runs after each successful discovery sync of Ulak, the only way Macs reach the compliance domain, so the results
 * describe the same Macs the asset inventory holds. The check stores nothing itself.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public interface ComplianceDevicePostureService {

    /**
     * Purpose:
     * Checks each enrolled Mac of the organization and gives one result per device rule for each.
     *
     * Bigger picture:
     * The inputs are read once for the whole organization: the Macs, the effective baseline and Apple's security
     * releases of their major versions. An input that is missing makes its rule UNKNOWN, never PASS.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization
     * @return one posture per enrolled Mac, ordered by serial number
     */
    List<ComplianceDevicePostureInternal> checkDevices(UUID organizationId);
}
