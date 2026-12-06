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
 * The writes of a discovery sync, each in a short transaction of its own, so no transaction is
 * open while a provider is read.
 */
public interface ComplianceDiscoveryRecordService {

    /**
     * Claims the source for a sync, creating its state row when absent.
     *
     * @param organizationId the organization
     * @param source         AZURE or GITHUB
     * @param runStart       the start of the run
     * @return false when another sync holds a claim younger than 15 minutes
     */
    boolean claim(UUID organizationId, ComplianceAssetSource source, Instant runStart);

    /**
     * Upserts every find of a complete result by type and external id and ends the run as a
     * success. A new find becomes a NEW asset with its default category and no key, owner or
     * C/I/A; a known find gets its provider columns and last seen refreshed and keeps every
     * reviewer field.
     *
     * @param organizationId the organization
     * @param result         the complete result of the source
     * @param runStart       the start of the run, the first and last seen of the finds
     */
    void recordSucceeded(UUID organizationId, ComplianceDiscoveryResult result, Instant runStart);

    /**
     * Ends a failed run: stores the error and releases the claim; no asset changes.
     *
     * @param organizationId the organization
     * @param source         AZURE or GITHUB
     * @param lastError      the error code
     */
    void recordFailed(UUID organizationId, ComplianceAssetSource source, String lastError);
}
