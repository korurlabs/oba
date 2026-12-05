package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceReadinessResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;

/**
 * Derives the status of a requirement and the readiness of a set of requirements.
 * Pure: no Spring, no repository, nothing stored.
 *
 * Status of one requirement, where the counted controls are its linked controls
 * whose outcome is not NOT_APPLICABLE (a control's workflow status never counts);
 * the first matching rule wins:
 * <ol>
 *   <li>NOT_APPLICABLE: the organization set the requirement as not applicable.</li>
 *   <li>NOT_IMPLEMENTED: no control counts, because none is linked or only controls
 *       with outcome NOT_APPLICABLE are.</li>
 *   <li>NOT_IMPLEMENTED: any counted control is FAIL or NO_LICENSE.</li>
 *   <li>IMPLEMENTED: every counted control is PASS.</li>
 *   <li>PARTIALLY_IMPLEMENTED: any counted control is PASS or PARTIAL.</li>
 *   <li>NOT_IMPLEMENTED: every counted control is TODO.</li>
 * </ol>
 *
 * Readiness of a set of requirements is
 * (2 IMPLEMENTED + PARTIALLY_IMPLEMENTED) * 100 / (2 applicable), rounded half up
 * as the compliance score rounds, where applicable is every requirement but the
 * NOT_APPLICABLE ones; zero applicable gives 0. NOT_IMPLEMENTED stays in the
 * denominator and adds nothing.
 */
public final class ComplianceReadinessCalculator {

    private ComplianceReadinessCalculator() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Derives the status of one requirement.
     *
     * @param applicable whether the requirement applies to the organization
     * @param outcomes   the current outcomes of its linked controls
     * @return the status
     */
    public static ComplianceRequirementStatus status(boolean applicable, Collection<ComplianceControlOutcome> outcomes) {
        if (!applicable) {
            return ComplianceRequirementStatus.NOT_APPLICABLE;
        }

        int counted = 0;
        int passed = 0;
        boolean anyFailed = false;
        boolean anyPassedInPart = false;
        for (ComplianceControlOutcome outcome : outcomes) {
            if (outcome == ComplianceControlOutcome.NOT_APPLICABLE) {
                continue;
            }
            counted++;
            if (outcome == ComplianceControlOutcome.FAIL || outcome == ComplianceControlOutcome.NO_LICENSE) {
                anyFailed = true;
            } else if (outcome == ComplianceControlOutcome.PASS) {
                passed++;
            } else if (outcome == ComplianceControlOutcome.PARTIAL) {
                anyPassedInPart = true;
            }
        }

        if (counted == 0 || anyFailed) {
            return ComplianceRequirementStatus.NOT_IMPLEMENTED;
        }
        if (passed == counted) {
            return ComplianceRequirementStatus.IMPLEMENTED;
        }
        if (passed > 0 || anyPassedInPart) {
            return ComplianceRequirementStatus.PARTIALLY_IMPLEMENTED;
        }
        return ComplianceRequirementStatus.NOT_IMPLEMENTED;
    }

    /**
     * Counts the statuses of a set of requirements and derives their readiness.
     *
     * @param statuses the status of every requirement in the set
     * @return the counts and the readiness percentage
     */
    public static ComplianceReadinessResponse readiness(Collection<ComplianceRequirementStatus> statuses) {
        int implemented = 0;
        int partiallyImplemented = 0;
        int notImplemented = 0;
        int notApplicable = 0;
        for (ComplianceRequirementStatus status : statuses) {
            switch (status) {
                case IMPLEMENTED -> implemented++;
                case PARTIALLY_IMPLEMENTED -> partiallyImplemented++;
                case NOT_IMPLEMENTED -> notImplemented++;
                case NOT_APPLICABLE -> notApplicable++;
            }
        }

        int applicable = statuses.size() - notApplicable;
        int percentage = 0;
        if (applicable > 0) {
            double achieved = 2.0 * implemented + partiallyImplemented;
            percentage = (int) Math.round(achieved * ComplianceFrameworkConstant.PERCENT / (2.0 * applicable));
        }
        return new ComplianceReadinessResponse(
                statuses.size(),
                applicable,
                notApplicable,
                implemented,
                partiallyImplemented,
                notImplemented,
                percentage);
    }
}
