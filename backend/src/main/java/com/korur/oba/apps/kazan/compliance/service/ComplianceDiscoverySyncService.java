package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Purpose:
 * Syncs the discovered assets of one source of an organization with what the provider holds now.
 *
 * Bigger picture:
 * Called by the daily scheduler for every organization and by an admin's manual sync; both take the source first,
 * so two runs never write the same finds.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public interface ComplianceDiscoverySyncService {

    /**
     * Purpose:
     * Claims the source, reads it with no transaction open and upserts what it found in one short
     * transaction. A provider failure is stored as the source's last error and changes no asset.
     *
     * Bigger picture:
     * The read runs outside a transaction, so a slow provider never holds a row lock while a reviewer works.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param source         AZURE or GITHUB
     * @return false when a sync of the same source was already running, so this one did nothing
     */
    boolean sync(UUID organizationId, ComplianceAssetSource source);

    /**
     * Purpose:
     * Syncs every source available to the organization now, one after the other, and returns
     * their states. A source already running is skipped and reported as running.
     *
     * Bigger picture:
     * Lets an admin see a change at a provider without waiting for the daily run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the state of each available source after the run
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException when every available
     *         source was already running
     */
    List<ComplianceDiscoverySourceResponse> syncNow(UUID organizationId);
}
