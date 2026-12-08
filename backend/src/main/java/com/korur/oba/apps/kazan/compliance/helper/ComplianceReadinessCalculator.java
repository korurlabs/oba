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
 * rows ({@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl}) and the
 * framework readiness ({@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceFrameworkQueryServiceImpl}),
 * so both always agree.
 *
 * Status of one requirement ({@link #status}), where the counted controls are its
 * linked controls whose outcome is not {@link ComplianceControlOutcome#NOT_APPLICABLE} (a control's
 * workflow status never counts). The first matching rule wins:
 * - {@link ComplianceRequirementStatus#NOT_APPLICABLE}: the organization set the requirement as
 *   not applicable.
 * - {@link ComplianceRequirementStatus#NOT_IMPLEMENTED}: no control counts, because none is linked
 *   or only controls with outcome {@link ComplianceControlOutcome#NOT_APPLICABLE} are.
 * - {@link ComplianceRequirementStatus#NOT_IMPLEMENTED}: any counted control is
 *   {@link ComplianceControlOutcome#FAIL} or {@link ComplianceControlOutcome#NO_LICENSE}.
 * - {@link ComplianceRequirementStatus#IMPLEMENTED}: every counted control is {@link ComplianceControlOutcome#PASS}.
 * - {@link ComplianceRequirementStatus#PARTIALLY_IMPLEMENTED}: any counted control is
 *   {@link ComplianceControlOutcome#PASS} or {@link ComplianceControlOutcome#PARTIAL}.
 * - {@link ComplianceRequirementStatus#NOT_IMPLEMENTED}: every counted control is {@link ComplianceControlOutcome#TODO}.
 *
 * Readiness of a set of requirements ({@link #readiness}) is
 * (2 IMPLEMENTED + PARTIALLY_IMPLEMENTED) * 100 / (2 applicable), rounded half up
 * as the compliance score rounds, where applicable is every requirement but the
 * NOT_APPLICABLE ones; zero applicable gives 0. NOT_IMPLEMENTED stays in the
 * denominator and adds nothing. The result is a {@link ComplianceReadinessResponse}.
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
     * Derives the {@link ComplianceRequirementStatus} of one requirement with the rules
     * of the class description.
     *
     * Bigger picture:
     * Called once per requirement row of the Statement of Applicability by
     * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl}, and per requirement
     * of each framework by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceFrameworkQueryServiceImpl};
     * the first matching rule wins.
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
        // The organization excluded this requirement in its Statement of Applicability.
        // Its controls do not matter then, so we return NOT_APPLICABLE before counting them.
        if (!applicable) {
            return ComplianceRequirementStatus.NOT_APPLICABLE;
        }

        // A control with outcome NOT_APPLICABLE never counts towards the requirement.
        int counted = 0;
        int passed = 0;
        boolean anyFailed = false;
        boolean anyPassedInPart = false;

        // Goal: each requirement row of the Statement of Applicability shows how far its controls are.
        // We walk the outcome of every linked control and tally what we need for the rules below.
        for (ComplianceControlOutcome outcome : outcomes) {
            // A control marked NOT_APPLICABLE does not apply to this organization.
            if (outcome == ComplianceControlOutcome.NOT_APPLICABLE) {
                // Skip it, so it neither helps nor hurts the requirement.
                continue;
            }
            counted++;

            // Sort the counted control into failed, passed or passed in part; TODO adds nothing here.
            if (outcome == ComplianceControlOutcome.FAIL || outcome == ComplianceControlOutcome.NO_LICENSE) {
                // A failed or unlicensed control means the requirement is not met, whatever the others say.
                anyFailed = true;
            } else if (outcome == ComplianceControlOutcome.PASS) {
                // A passed control counts towards IMPLEMENTED, which needs every counted control to pass.
                passed++;
            } else if (outcome == ComplianceControlOutcome.PARTIAL) {
                // A partly passed control is enough for PARTIALLY_IMPLEMENTED when none failed.
                anyPassedInPart = true;
            }
        }

        // No counted control, or one that failed, leaves the requirement not implemented.
        if (counted == 0 || anyFailed) {
            return ComplianceRequirementStatus.NOT_IMPLEMENTED;
        }

        // Every counted control passed, so the requirement is fully met.
        if (passed == counted) {
            return ComplianceRequirementStatus.IMPLEMENTED;
        }

        // Some progress and no failure: at least one control passed fully or in part.
        if (passed > 0 || anyPassedInPart) {
            return ComplianceRequirementStatus.PARTIALLY_IMPLEMENTED;
        }

        // Only TODO controls are left, so no work has been done for this requirement yet.
        return ComplianceRequirementStatus.NOT_IMPLEMENTED;
    }

    /**
     * Purpose:
     * Counts the statuses of a set of requirements and derives their readiness as a
     * {@link ComplianceReadinessResponse}.
     *
     * Bigger picture:
     * Gives each framework one comparable percentage, rounded half up as the
     * compliance score rounds. Called by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceFrameworkQueryServiceImpl}
     * with the statuses {@link #status} derived for every requirement of a framework.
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

        // Goal: the Compliance Score page shows one readiness percentage per framework (ISO 27001, NIS2...).
        // We walk the status of every requirement of the framework and count each kind.
        for (ComplianceRequirementStatus status : statuses) {
            // Each status adds one to its own counter; the counts are also shown next to the percentage.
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

        // A framework whose requirements were all excluded has nothing to be ready for. It stays at 0%
        // instead of dividing by zero.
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
