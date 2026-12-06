package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;

/**
 * Read service of the discovery sources of an organization.
 */
public interface ComplianceDiscoveryQueryService {

    /**
     * Lists the sync state of every source available to the organization, Azure before GitHub,
     * with the number of finds waiting for review and the number missing.
     *
     * @param organizationId the organization of the request
     * @return one entry per available source; empty when none is set up
     */
    List<ComplianceDiscoverySourceResponse> listSources(UUID organizationId);
}
