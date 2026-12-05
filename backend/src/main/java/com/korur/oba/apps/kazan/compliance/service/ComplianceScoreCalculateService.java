package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreCalculation;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;

/**
 * Computes a compliance score from controls. Pure: it reads and writes nothing.
 */
public interface ComplianceScoreCalculateService {

    /**
     * Scores the controls with the weighted formula. Each control whose outcome has
     * a factor adds its weight to the possible weight and weight times factor
     * to the achieved weight; the percentage is the rounded ratio. The same
     * runs per category, and a control without category counts only overall.
     *
     * @param controls the controls of one organization
     * @return the score, UNKNOWN with 0 when no control is scorable
     */
    ComplianceScoreCalculation calculate(List<ComplianceControl> controls);
}
