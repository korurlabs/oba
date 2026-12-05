package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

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
 *   <li>GAP: no control counts, because none is linked or only controls with
 *       outcome NOT_APPLICABLE are.</li>
 *   <li>NOT_MET: any counted control is FAIL or NO_LICENSE.</li>
 *   <li>MET: every counted control is PASS.</li>
 *   <li>PARTIAL: any counted control is PASS or PARTIAL.</li>
 *   <li>UNKNOWN: every counted control is TODO.</li>
 * </ol>
 *
 * Readiness of a set of requirements is (2 MET + PARTIAL) * 100 / (2 applicable),
 * rounded half up as the compliance score rounds, where applicable is every
 * requirement but the NOT_APPLICABLE ones; zero applicable gives 0. GAP, NOT_MET
 * and UNKNOWN stay in the denominator and add nothing.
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
        List<ComplianceControlOutcome> counted = outcomes.stream()
                .filter(outcome -> outcome != ComplianceControlOutcome.NOT_APPLICABLE)
                .toList();
        if (counted.isEmpty()) {
            return ComplianceRequirementStatus.GAP;
        }
        if (counted.stream().anyMatch(outcome -> outcome == ComplianceControlOutcome.FAIL
                || outcome == ComplianceControlOutcome.NO_LICENSE)) {
            return ComplianceRequirementStatus.NOT_MET;
        }
        if (counted.stream().allMatch(outcome -> outcome == ComplianceControlOutcome.PASS)) {
            return ComplianceRequirementStatus.MET;
        }
        if (counted.stream().anyMatch(outcome -> outcome == ComplianceControlOutcome.PASS
                || outcome == ComplianceControlOutcome.PARTIAL)) {
            return ComplianceRequirementStatus.PARTIAL;
        }
        return ComplianceRequirementStatus.UNKNOWN;
    }

    /**
     * Counts the statuses of a set of requirements and derives their readiness.
     *
     * @param statuses the status of every requirement in the set
     * @return the counts and the readiness percentage
     */
    public static ComplianceReadinessResponse readiness(Collection<ComplianceRequirementStatus> statuses) {
        Map<ComplianceRequirementStatus, Integer> counts = new EnumMap<>(ComplianceRequirementStatus.class);
        for (ComplianceRequirementStatus status : statuses) {
            counts.merge(status, 1, Integer::sum);
        }
        int met = counts.getOrDefault(ComplianceRequirementStatus.MET, 0);
        int partial = counts.getOrDefault(ComplianceRequirementStatus.PARTIAL, 0);
        int notApplicable = counts.getOrDefault(ComplianceRequirementStatus.NOT_APPLICABLE, 0);
        int applicable = statuses.size() - notApplicable;
        int percentage = applicable == 0
                ? 0
                : (int) Math.round((2.0 * met + partial) * ComplianceFrameworkConstant.PERCENT / (2.0 * applicable));
        return new ComplianceReadinessResponse(
                statuses.size(),
                applicable,
                notApplicable,
                met,
                partial,
                counts.getOrDefault(ComplianceRequirementStatus.NOT_MET, 0),
                counts.getOrDefault(ComplianceRequirementStatus.UNKNOWN, 0),
                counts.getOrDefault(ComplianceRequirementStatus.GAP, 0),
                percentage);
    }
}
