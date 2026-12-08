package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;

/**
 * Purpose:
 * Read service of the discovery sources of an organization.
 *
 * Bigger picture:
 * The review screen and the manual sync both answer with the state of each source, so the admin sees when a source
 * last ran, whether it failed and how many finds need attention.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public interface ComplianceDiscoveryQueryService {

    /**
     * Purpose:
     * Lists the sync state of every source available to the organization, Azure before GitHub,
     * with the number of finds waiting for review and the number missing.
     *
     * Bigger picture:
     * A source the organization has not connected is left out, so the screen offers only what can be synced.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return one entry per available source; empty when none is set up
     */
    List<ComplianceDiscoverySourceResponse> listSources(UUID organizationId);
}
