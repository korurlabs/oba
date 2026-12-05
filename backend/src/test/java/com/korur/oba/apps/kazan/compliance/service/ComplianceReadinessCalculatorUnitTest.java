package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceReadinessResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;

import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.FAIL;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.NO_LICENSE;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.PARTIAL;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.PASS;
import static com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome.TODO;

/**
 * The status rules of a requirement and the readiness formula, table-driven.
 */
class ComplianceReadinessCalculatorUnitTest {

    private static Stream<Arguments> statuses() {
        return Stream.of(
                Arguments.of(true, List.of(), ComplianceRequirementStatus.GAP),
                Arguments.of(true, List.of(ComplianceControlOutcome.NOT_APPLICABLE), ComplianceRequirementStatus.GAP),
                Arguments.of(true, List.of(ComplianceControlOutcome.NOT_APPLICABLE, ComplianceControlOutcome.NOT_APPLICABLE),
                        ComplianceRequirementStatus.GAP),
                Arguments.of(true, List.of(PASS), ComplianceRequirementStatus.MET),
                Arguments.of(true, List.of(PASS, PASS), ComplianceRequirementStatus.MET),
                Arguments.of(true, List.of(PASS, ComplianceControlOutcome.NOT_APPLICABLE), ComplianceRequirementStatus.MET),
                Arguments.of(true, List.of(PASS, PARTIAL), ComplianceRequirementStatus.PARTIAL),
                Arguments.of(true, List.of(PARTIAL), ComplianceRequirementStatus.PARTIAL),
                Arguments.of(true, List.of(PASS, TODO), ComplianceRequirementStatus.PARTIAL),
                Arguments.of(true, List.of(PASS, FAIL), ComplianceRequirementStatus.NOT_MET),
                Arguments.of(true, List.of(PARTIAL, FAIL), ComplianceRequirementStatus.NOT_MET),
                Arguments.of(true, List.of(FAIL), ComplianceRequirementStatus.NOT_MET),
                Arguments.of(true, List.of(TODO, FAIL), ComplianceRequirementStatus.NOT_MET),
                Arguments.of(true, List.of(TODO, NO_LICENSE), ComplianceRequirementStatus.NOT_MET),
                Arguments.of(true, List.of(NO_LICENSE), ComplianceRequirementStatus.NOT_MET),
                Arguments.of(true, List.of(TODO), ComplianceRequirementStatus.UNKNOWN),
                Arguments.of(true, List.of(TODO, TODO, ComplianceControlOutcome.NOT_APPLICABLE),
                        ComplianceRequirementStatus.UNKNOWN),
                Arguments.of(false, List.of(PASS, PASS), ComplianceRequirementStatus.NOT_APPLICABLE),
                Arguments.of(false, List.of(), ComplianceRequirementStatus.NOT_APPLICABLE));
    }

    @ParameterizedTest
    @MethodSource("statuses")
    void status_followsTheRulesInOrder(boolean applicable, List<ComplianceControlOutcome> outcomes,
                                       ComplianceRequirementStatus expected) {
        assertThat(ComplianceReadinessCalculator.status(applicable, outcomes)).isEqualTo(expected);
    }

    private static List<ComplianceRequirementStatus> of(int notApplicable, int gap, int met, int partial, int notMet,
                                                        int unknown) {
        List<ComplianceRequirementStatus> statuses = new ArrayList<>();
        statuses.addAll(Collections.nCopies(notApplicable, ComplianceRequirementStatus.NOT_APPLICABLE));
        statuses.addAll(Collections.nCopies(gap, ComplianceRequirementStatus.GAP));
        statuses.addAll(Collections.nCopies(met, ComplianceRequirementStatus.MET));
        statuses.addAll(Collections.nCopies(partial, ComplianceRequirementStatus.PARTIAL));
        statuses.addAll(Collections.nCopies(notMet, ComplianceRequirementStatus.NOT_MET));
        statuses.addAll(Collections.nCopies(unknown, ComplianceRequirementStatus.UNKNOWN));
        return statuses;
    }

    @Test
    void readiness_workedExample_is56() {
        ComplianceReadinessResponse readiness = ComplianceReadinessCalculator.readiness(of(1, 2, 4, 2, 1, 0));

        assertThat(readiness).isEqualTo(new ComplianceReadinessResponse(10, 9, 1, 4, 2, 1, 0, 2, 56));
    }

    @Test
    void readiness_zeroApplicable_isZeroWithApplicableCountZero() {
        assertThat(ComplianceReadinessCalculator.readiness(of(3, 0, 0, 0, 0, 0)))
                .isEqualTo(new ComplianceReadinessResponse(3, 0, 3, 0, 0, 0, 0, 0, 0));
        assertThat(ComplianceReadinessCalculator.readiness(List.of()))
                .isEqualTo(new ComplianceReadinessResponse(0, 0, 0, 0, 0, 0, 0, 0, 0));
    }

    @Test
    void readiness_notApplicableLeavesBothSides() {
        assertThat(ComplianceReadinessCalculator.readiness(of(5, 0, 1, 0, 0, 0)).readinessPercentage()).isEqualTo(100);
    }

    @Test
    void readiness_gapNotMetAndUnknownStayInTheDenominator() {
        assertThat(ComplianceReadinessCalculator.readiness(of(0, 1, 1, 0, 0, 0)).readinessPercentage()).isEqualTo(50);
        assertThat(ComplianceReadinessCalculator.readiness(of(0, 0, 1, 0, 1, 0)).readinessPercentage()).isEqualTo(50);
        assertThat(ComplianceReadinessCalculator.readiness(of(0, 0, 1, 0, 0, 1)).readinessPercentage()).isEqualTo(50);
    }

    @Test
    void readiness_roundsHalfUp() {
        // One PARTIAL of four: 12.5 -> 13.
        assertThat(ComplianceReadinessCalculator.readiness(of(0, 3, 0, 1, 0, 0)).readinessPercentage()).isEqualTo(13);
    }
}
