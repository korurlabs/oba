package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;

/**
 * Purpose:
 * Holds the score an organization had at the end of one business day, built by
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceScoreTrendService}.
 *
 * Bigger picture:
 * One point of the trend chart; the score query service maps it to
 * {@link com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreTrendPointResponse}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 * @param date            business day
 * @param scorePercentage score percentage of that day
 * @param scoreLevel      band of that day's score
 */
public record ComplianceScoreTrendPoint(

        // The business day the score held at its end.
        LocalDate date,

        // The score percentage of that day, from 0 to 100.
        int scorePercentage,

        // The risk band of that day's score.
        ComplianceScoreLevel scoreLevel
) {
}
