package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Purpose:
 * Returns the sync state of one discovery source of the organization.
 *
 * Bigger picture:
 * Returned by GET /kazan/compliance/discovery/sources and POST /kazan/compliance/discovery/sync, built by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceDiscoveryQueryServiceImpl}. It tells the admin
 * whether the finds of the source are current and how many need attention.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param source          AZURE or GITHUB
 * @param lastRunAt       the last finished run, successful or not; null before the first
 * @param lastSucceededAt the start of the last run that read everything; null before the first
 * @param lastError       the error code of the last failed run, null after a success
 * @param running         whether a sync of the source runs now
 * @param newCount        finds of the source waiting for review
 * @param missingCount    finds of the source the last successful run did not see
 */
public record ComplianceDiscoverySourceResponse(

        // The source this state belongs to.
        @Schema(description = "The source", requiredMode = Schema.RequiredMode.REQUIRED, example = "AZURE")
        ComplianceAssetSource source,

        // When the last run ended, so the admin sees how fresh the finds are.
        @Schema(description = "The last finished run, successful or not", nullable = true,
                example = "2026-12-06T05:00:12Z")
        Instant lastRunAt,

        // When the last complete read started; finds not seen since then count as missing.
        @Schema(description = "The start of the last run that read everything of the source", nullable = true,
                example = "2026-12-06T05:00:00Z")
        Instant lastSucceededAt,

        // Why the last run failed, so the admin can fix the connection.
        @Schema(description = "The error code of the last failed run, null after a success", nullable = true,
                example = "AZR_UPS_006")
        String lastError,

        // Whether a live sync holds the source, so the screen can wait for it.
        @Schema(description = "Whether a sync of the source runs now", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "false")
        boolean running,

        // How many finds wait for a review.
        @Schema(description = "Finds of the source waiting for review", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "12")
        int newCount,

        // How many finds the provider no longer listed.
        @Schema(description = "Finds of the source the last successful run did not see",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
        int missingCount
) {
}
