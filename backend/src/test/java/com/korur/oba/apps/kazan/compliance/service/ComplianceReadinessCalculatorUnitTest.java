package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceReadinessResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;

import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.FAIL;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.NO_LICENSE;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.PARTIAL;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.PASS;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.TODO;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus.IMPLEMENTED;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus.NOT_APPLICABLE;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus.NOT_IMPLEMENTED;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus.PARTIALLY_IMPLEMENTED;

/**
 * The status rules of a requirement and the readiness formula, table-driven.
 */
class ComplianceReadinessCalculatorUnitTest {

    private static final ComplianceControlOutcome OUT_OF_SCOPE = ComplianceControlOutcome.NOT_APPLICABLE;

    private static List<Arguments> statuses() {
        List<Arguments> rows = new ArrayList<>();
        // No control counts.
        rows.add(Arguments.of(true, List.of(), NOT_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(OUT_OF_SCOPE), NOT_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(OUT_OF_SCOPE, OUT_OF_SCOPE), NOT_IMPLEMENTED));
        // Every counted control passed.
        rows.add(Arguments.of(true, List.of(PASS), IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(PASS, PASS), IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(PASS, OUT_OF_SCOPE), IMPLEMENTED));
        // Some passed, in full or in part, and none failed.
        rows.add(Arguments.of(true, List.of(PASS, PARTIAL), PARTIALLY_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(PARTIAL), PARTIALLY_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(PASS, TODO), PARTIALLY_IMPLEMENTED));
        // Any failure or missing license.
        rows.add(Arguments.of(true, List.of(PASS, FAIL), NOT_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(PARTIAL, FAIL), NOT_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(FAIL), NOT_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(TODO, FAIL), NOT_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(TODO, NO_LICENSE), NOT_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(NO_LICENSE), NOT_IMPLEMENTED));
        // Everything still to do.
        rows.add(Arguments.of(true, List.of(TODO), NOT_IMPLEMENTED));
        rows.add(Arguments.of(true, List.of(TODO, TODO, OUT_OF_SCOPE), NOT_IMPLEMENTED));
        // Not applicable wins over any control.
        rows.add(Arguments.of(false, List.of(PASS, PASS), NOT_APPLICABLE));
        rows.add(Arguments.of(false, List.of(), NOT_APPLICABLE));
        return rows;
    }

    @ParameterizedTest
    @MethodSource("statuses")
    void status_followsTheRulesInOrder(boolean applicable, List<ComplianceControlOutcome> outcomes,
                                       ComplianceRequirementStatus expected) {
        assertThat(ComplianceReadinessCalculator.status(applicable, outcomes)).isEqualTo(expected);
    }

    private static List<ComplianceRequirementStatus> of(int notApplicable, int implemented, int partiallyImplemented,
                                                        int notImplemented) {
        List<ComplianceRequirementStatus> statuses = new ArrayList<>();
        for (int i = 0; i < notApplicable; i++) {
            statuses.add(NOT_APPLICABLE);
        }
        for (int i = 0; i < implemented; i++) {
            statuses.add(IMPLEMENTED);
        }
        for (int i = 0; i < partiallyImplemented; i++) {
            statuses.add(PARTIALLY_IMPLEMENTED);
        }
        for (int i = 0; i < notImplemented; i++) {
            statuses.add(NOT_IMPLEMENTED);
        }
        return statuses;
    }

    @Test
    void readiness_workedExample_is56() {
        // Ten requirements: 1 not applicable, 4 implemented, 2 partially, 3 not implemented.
        ComplianceReadinessResponse readiness = ComplianceReadinessCalculator.readiness(of(1, 4, 2, 3));

        assertThat(readiness).isEqualTo(new ComplianceReadinessResponse(10, 9, 1, 4, 2, 3, 56));
    }

    @Test
    void readiness_zeroApplicable_isZeroWithApplicableCountZero() {
        assertThat(ComplianceReadinessCalculator.readiness(of(3, 0, 0, 0)))
                .isEqualTo(new ComplianceReadinessResponse(3, 0, 3, 0, 0, 0, 0));
        assertThat(ComplianceReadinessCalculator.readiness(List.of()))
                .isEqualTo(new ComplianceReadinessResponse(0, 0, 0, 0, 0, 0, 0));
    }

    @Test
    void readiness_notApplicableLeavesBothSides() {
        assertThat(ComplianceReadinessCalculator.readiness(of(5, 1, 0, 0)).readinessPercentage()).isEqualTo(100);
    }

    @Test
    void readiness_notImplementedStaysInTheDenominator() {
        assertThat(ComplianceReadinessCalculator.readiness(of(0, 1, 0, 1)).readinessPercentage()).isEqualTo(50);
    }

    @Test
    void readiness_roundsHalfUp() {
        // One partially implemented of four: 12.5 -> 13.
        assertThat(ComplianceReadinessCalculator.readiness(of(0, 0, 1, 3)).readinessPercentage()).isEqualTo(13);
    }
}
