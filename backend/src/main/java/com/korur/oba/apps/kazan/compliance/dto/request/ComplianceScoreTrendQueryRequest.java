package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceScoreConstant;

/**
 * Purpose:
 * Carries the window length of the compliance score trend, the query of
 * GET /kazan/compliance/trend, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceScoreController#getComplianceScoreTrend}.
 *
 * Bigger picture:
 * The window is clamped rather than refused, so any whole number gives a trend;
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceScoreTrendService}
 * clamps it to the limits in
 * {@link com.korur.oba.apps.kazan.compliance.constant.ComplianceScoreConstant}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@Schema(description = "Query parameters of the compliance score trend")
@Getter
@Setter
@NoArgsConstructor
@ToString
public class ComplianceScoreTrendQueryRequest {

    // Number of business days the trend covers, ending with today.
    @Schema(description = "Window length in days, clamped to 1 to 365; 30 when absent", nullable = true,
            example = "30")
    private Integer days = ComplianceScoreConstant.DEFAULT_TREND_DAYS;
}
