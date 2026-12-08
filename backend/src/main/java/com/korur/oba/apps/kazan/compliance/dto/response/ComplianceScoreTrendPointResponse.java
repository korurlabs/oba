package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.LocalDate;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;

/**
 * Purpose:
 * Returns the compliance score of one business day, one point of the trend chart.
 *
 * Bigger picture:
 * Mapped from {@link com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreTrendPoint};
 * the trend endpoint answers a list of them, oldest first.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 * @param date the business day
 * @param scorePercentage the score percentage of that day
 * @param scoreLevel the risk band of that day's score
 */
@Schema(description = "Compliance score of one business day")
public record ComplianceScoreTrendPointResponse(

        // Business day the score held at its end.
        @Schema(description = "Business day", example = "2026-11-25")
        LocalDate date,

        // The score percentage of that day, from 0 to 100.
        @Schema(description = "Score percentage, 0 to 100", example = "72")
        int scorePercentage,

        // The risk band of that day's score.
        @Schema(description = "Risk band of the score", example = "LOW")
        ComplianceScoreLevel scoreLevel
) {
}
