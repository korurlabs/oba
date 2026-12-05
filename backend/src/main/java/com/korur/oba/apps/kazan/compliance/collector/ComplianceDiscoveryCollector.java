package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Reads one source of compliance assets for an organization. A collector only reads its provider
 * and writes nothing; it is called with no transaction open.
 */
public interface ComplianceDiscoveryCollector {

    /**
     * Returns the source this collector reads.
     *
     * @return AZURE or GITHUB, never MANUAL
     */
    ComplianceAssetSource source();

    /**
     * Tells whether the source is set up for the organization.
     *
     * @param organizationId the organization
     * @return true when {@link #collect} can read it
     */
    boolean isAvailable(UUID organizationId);

    /**
     * Lists every organization the source is set up for, for the daily job.
     *
     * @return the organization IDs, each once
     */
    List<UUID> listAvailableOrganizationIds();

    /**
     * Reads everything the source holds for the organization. The result is complete, or the
     * call throws: it never returns a partial list.
     *
     * @param organizationId the organization, for which {@link #isAvailable} is true
     * @return every object found
     */
    ComplianceDiscoveryResult collect(UUID organizationId);
}
