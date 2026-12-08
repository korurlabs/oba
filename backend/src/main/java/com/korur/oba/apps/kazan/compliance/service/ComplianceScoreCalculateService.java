package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreCalculation;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;

/**
 * Purpose:
 * Computes a compliance score from a list of controls. Pure: it reads and writes nothing.
 *
 * Bigger picture:
 * The one place the score formula lives. {@link ComplianceScoreService} uses it to
 * store the score after a control change, and {@link ComplianceScoreQueryService} uses
 * it to compute the percentage per category on every read, so both always agree.
 * Implemented by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreCalculateServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public interface ComplianceScoreCalculateService {

    /**
     * Purpose:
     * Scores the controls with the weighted formula.
     *
     * Bigger picture:
     * Each control whose outcome has a factor
     * ({@link com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome#scoreFactor})
     * adds its weight to the possible weight and weight times factor to the achieved
     * weight; the percentage is the rounded ratio. The same runs per category, and a
     * control without category counts only overall.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param controls the controls of one organization
     * @return the score, {@link com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel#UNKNOWN}
     *         with 0 when no control is scorable
     */
    ComplianceScoreCalculation calculate(List<ComplianceControl> controls);
}
