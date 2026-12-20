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
 * Purpose:
 * Reads one source of compliance assets for an organization.
 *
 * Bigger picture:
 * The discovery sync picks one collector per source. A collector only reads its provider and
 * writes nothing; it is called with no transaction open, so a slow provider never holds a lock.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public interface ComplianceDiscoveryCollector {

    /**
     * Purpose:
     * Returns the source this collector reads.
     *
     * Bigger picture:
     * The sync and the sources list pick the collector of a source by this value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return AZURE, GITHUB or ULAK, never MANUAL
     */
    ComplianceAssetSource source();

    /**
     * Purpose:
     * Tells whether the source is set up for the organization.
     *
     * Bigger picture:
     * The sources list shows, and a manual sync runs, only the sources set up.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @return true when {@link #collect} can read it
     */
    boolean isAvailable(UUID organizationId);

    /**
     * Purpose:
     * Lists every organization the source is set up for.
     *
     * Bigger picture:
     * The daily job syncs the source for exactly these organizations.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the organization IDs, each once
     */
    List<UUID> listAvailableOrganizationIds();

    /**
     * Purpose:
     * Reads everything the source holds for the organization.
     *
     * Bigger picture:
     * The result is complete, or the call throws: it never returns a partial list, because the
     * sync marks every known find that is not in the result as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization, for which {@link #isAvailable} is true
     * @return every object found
     */
    ComplianceDiscoveryResult collect(UUID organizationId);
}
