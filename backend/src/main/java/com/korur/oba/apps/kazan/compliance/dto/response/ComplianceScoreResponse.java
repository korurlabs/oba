package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;

/**
 * Purpose:
 * Returns the current compliance score of an organization, its band and its
 * breakdown per category.
 *
 * Bigger picture:
 * The headline number of the compliance overview. Percentage and level come from the
 * stored score row; the breakdown and the scorable count are computed from the
 * controls when the score is read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param scorePercentage weighted score over the scorable controls, 0 to 100
 * @param scoreLevel risk band of the percentage
 * @param breakdownByCategory percentage per category name
 * @param scorableControlCount number of controls whose outcome counts
 * @param lastCalculatedAt moment of the last recalculation, or null
 */
@Schema(description = "Current compliance score of the organization")
public record ComplianceScoreResponse(

        // Weighted score over the scorable controls; 0 when none is scorable.
        @Schema(description = "Score percentage, 0 to 100", example = "72")
        int scorePercentage,

        // Risk band of the percentage; UNKNOWN when no control is scorable.
        @Schema(description = "Risk band of the score", example = "LOW")
        ComplianceScoreLevel scoreLevel,

        // Percentage per category name; a category without scorable controls has no key.
        @Schema(description = "Percentage per control category", example = "{\"IDENTITY\": 80, \"DATA\": 50}")
        Map<String, Integer> breakdownByCategory,

        // Number of controls whose outcome counts toward the score.
        @Schema(description = "Number of scorable controls", example = "12")
        int scorableControlCount,

        // Last recalculation; null before the first one.
        @Schema(description = "Last recalculation timestamp", nullable = true, example = "2026-11-25T09:30:00Z")
        Instant lastCalculatedAt
) {
}
