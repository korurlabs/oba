package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Purpose:
 * The writes of a discovery sync, each in a short transaction of its own.
 *
 * Bigger picture:
 * The sync service reads the provider with no transaction open and calls these writes before and after the read,
 * so a slow provider never holds a database connection or a row lock.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public interface ComplianceDiscoveryRecordService {

    /**
     * Purpose:
     * Claims the source for a sync, creating its state row when absent.
     *
     * Bigger picture:
     * The claim keeps the scheduled sync and a manual sync from writing the same finds at once; a claim older than
     * the stale limit was left by a sync that died and may be taken over.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param source         AZURE or GITHUB
     * @param runStart       the start of the run
     * @return false when another sync holds a claim younger than 15 minutes
     */
    boolean claim(UUID organizationId, ComplianceAssetSource source, Instant runStart);

    /**
     * Purpose:
     * Upserts every find of a complete result by type and external id and ends the run as a
     * success. A new find becomes a NEW asset with its default category and no key, owner or
     * C/I/A; a known find gets its provider columns and last seen refreshed and keeps every
     * reviewer field.
     *
     * Bigger picture:
     * A known find whose provider data did not change only gets its last-seen time, without a new version, so a
     * reviewer's open list stays valid across a sync.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param result         the complete result of the source
     * @param runStart       the start of the run, the first and last seen of the finds
     */
    void recordSucceeded(UUID organizationId, ComplianceDiscoveryResult result, Instant runStart);

    /**
     * Purpose:
     * Ends a failed run: stores the error and releases the claim; no asset changes.
     *
     * Bigger picture:
     * An outage never makes finds look gone, and the released claim lets the next run start at once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @param source         AZURE or GITHUB
     * @param lastError      the error code
     */
    void recordFailed(UUID organizationId, ComplianceAssetSource source, String lastError);
}
