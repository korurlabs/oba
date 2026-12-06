package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Sync state of one discovery source of the organization.
 *
 * @param source          AZURE or GITHUB
 * @param lastRunAt       the last finished run, successful or not; null before the first
 * @param lastSucceededAt the start of the last run that read everything; null before the first
 * @param lastError       the error code of the last failed run, null after a success
 * @param running         whether a sync of the source runs now
 * @param newCount        finds of the source waiting for review
 * @param missingCount    finds of the source the last successful run did not see
 */
public record ComplianceDiscoverySourceResponse(

        @Schema(description = "The source", requiredMode = Schema.RequiredMode.REQUIRED, example = "AZURE")
        ComplianceAssetSource source,

        @Schema(description = "The last finished run, successful or not", nullable = true)
        Instant lastRunAt,

        @Schema(description = "The start of the last run that read everything of the source", nullable = true)
        Instant lastSucceededAt,

        @Schema(description = "The error code of the last failed run, null after a success", nullable = true,
                example = "AZR_UPS_006")
        String lastError,

        @Schema(description = "Whether a sync of the source runs now", requiredMode = Schema.RequiredMode.REQUIRED)
        boolean running,

        @Schema(description = "Finds of the source waiting for review", requiredMode = Schema.RequiredMode.REQUIRED)
        int newCount,

        @Schema(description = "Finds of the source the last successful run did not see", requiredMode = Schema.RequiredMode.REQUIRED)
        int missingCount
) {
}
