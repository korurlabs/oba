package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceReadinessResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;

/**
 * Purpose:
 * Derives the status of a requirement and the readiness of a set of requirements.
 * The class reads no database and stores nothing; callers pass the applicability
 * and the outcomes.
 *
 * Bigger picture:
 * The single home of the Statement of Applicability rules, shared by the requirement
 * rows and the framework readiness so both always agree.
 *
 * Status of one requirement, where the counted controls are its linked controls
 * whose outcome is not NOT_APPLICABLE (a control's workflow status never counts).
 * The first matching rule wins:
 * - NOT_APPLICABLE: the organization set the requirement as not applicable.
 * - NOT_IMPLEMENTED: no control counts, because none is linked or only controls
 *   with outcome NOT_APPLICABLE are.
 * - NOT_IMPLEMENTED: any counted control is FAIL or NO_LICENSE.
 * - IMPLEMENTED: every counted control is PASS.
 * - PARTIALLY_IMPLEMENTED: any counted control is PASS or PARTIAL.
 * - NOT_IMPLEMENTED: every counted control is TODO.
 *
 * Readiness of a set of requirements is
 * (2 IMPLEMENTED + PARTIALLY_IMPLEMENTED) * 100 / (2 applicable), rounded half up
 * as the compliance score rounds, where applicable is every requirement but the
 * NOT_APPLICABLE ones; zero applicable gives 0. NOT_IMPLEMENTED stays in the
 * denominator and adds nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
public class ComplianceReadinessCalculator {

    /**
     * Purpose:
     * Derives the status of one requirement with the rules of the class description.
     *
     * Bigger picture:
     * Called once per requirement row; the first matching rule wins.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param applicable whether the requirement applies to the organization
     * @param outcomes   the current outcomes of its linked controls
     * @return the status
     */
    public ComplianceRequirementStatus status(boolean applicable, Collection<ComplianceControlOutcome> outcomes) {
        if (!applicable) {
            return ComplianceRequirementStatus.NOT_APPLICABLE;
        }

        // A control with outcome NOT_APPLICABLE never counts towards the requirement.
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

        // No counted control, or one that failed, leaves the requirement not implemented.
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
     * Purpose:
     * Counts the statuses of a set of requirements and derives their readiness.
     *
     * Bigger picture:
     * Gives each framework one comparable percentage, rounded half up as the
     * compliance score rounds.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param statuses the status of every requirement in the set
     * @return the counts and the readiness percentage
     */
    public ComplianceReadinessResponse readiness(Collection<ComplianceRequirementStatus> statuses) {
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

        // A fully implemented requirement weighs 2, a partial one 1; zero applicable gives 0.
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
