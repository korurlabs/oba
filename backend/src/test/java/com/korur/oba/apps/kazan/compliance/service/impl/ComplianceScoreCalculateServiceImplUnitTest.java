package com.korur.oba.apps.kazan.compliance.service.impl;

// 2. Third-party
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreCalculation;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;

class ComplianceScoreCalculateServiceImplUnitTest {

    private final ComplianceScoreCalculateServiceImpl service = new ComplianceScoreCalculateServiceImpl();

    private static ComplianceControl control(int weight, ComplianceControlOutcome outcome, ComplianceControlCategory category) {
        return ComplianceControl.builder().weight(weight).outcome(outcome).category(category).build();
    }

    @Test
    void calculate_noControls_isUnknownAndNotScorable() {
        ComplianceScoreCalculation result = service.calculate(List.of());

        assertThat(result.scorable()).isFalse();
        assertThat(result.scorePercentage()).isZero();
        assertThat(result.scoreLevel()).isEqualTo(ComplianceScoreLevel.UNKNOWN);
        assertThat(result.breakdownByCategory()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = ComplianceControlOutcome.class, names = {"NO_LICENSE", "NOT_APPLICABLE"})
    void calculate_onlyUnscoredOutcomes_isUnknown(ComplianceControlOutcome outcome) {
        ComplianceScoreCalculation result = service.calculate(List.of(control(10, outcome, ComplianceControlCategory.DEVICES)));

        assertThat(result.scorable()).isFalse();
        assertThat(result.scoreLevel()).isEqualTo(ComplianceScoreLevel.UNKNOWN);
        assertThat(result.breakdownByCategory()).isEmpty();
    }

    @Test
    void calculate_weightsAndFactors_weighsEachOutcome() {
        // achieved 10 + 10 * 0.5 + 0 + 0 = 15 of 40, which is 37.5 and rounds up to 38.
        ComplianceScoreCalculation result = service.calculate(List.of(
                control(10, ComplianceControlOutcome.PASS, null),
                control(10, ComplianceControlOutcome.PARTIAL, null),
                control(10, ComplianceControlOutcome.FAIL, null),
                control(10, ComplianceControlOutcome.TODO, null)));

        assertThat(result.scorable()).isTrue();
        assertThat(result.scorePercentage()).isEqualTo(38);
        assertThat(result.scoreLevel()).isEqualTo(ComplianceScoreLevel.HIGH);
    }

    @Test
    void calculate_unscoredOutcomes_neitherRaiseNorLowerTheScore() {
        ComplianceScoreCalculation result = service.calculate(List.of(
                control(10, ComplianceControlOutcome.PASS, null),
                control(90, ComplianceControlOutcome.NO_LICENSE, null),
                control(90, ComplianceControlOutcome.NOT_APPLICABLE, null)));

        assertThat(result.scorePercentage()).isEqualTo(100);
        assertThat(result.scoreLevel()).isEqualTo(ComplianceScoreLevel.MINIMAL);
    }

    @Test
    void calculate_todoOutcome_countsAsFailure() {
        ComplianceScoreCalculation result = service.calculate(List.of(
                control(1, ComplianceControlOutcome.PASS, null), control(1, ComplianceControlOutcome.TODO, null)));

        assertThat(result.scorePercentage()).isEqualTo(50);
    }

    @Test
    void calculate_halfPercentage_roundsUp() {
        // 2 * 0.5 of 8 is 12.5.
        ComplianceScoreCalculation result = service.calculate(List.of(
                control(2, ComplianceControlOutcome.PARTIAL, null), control(6, ComplianceControlOutcome.FAIL, null)));

        assertThat(result.scorePercentage()).isEqualTo(13);
        assertThat(result.scoreLevel()).isEqualTo(ComplianceScoreLevel.CRITICAL);
    }

    @Test
    void calculate_categories_giveOnePercentagePerCategoryInDeclarationOrder() {
        List<ComplianceControl> controls = new ArrayList<>(List.of(
                control(3, ComplianceControlOutcome.PASS, ComplianceControlCategory.COMPLIANCE),
                control(1, ComplianceControlOutcome.FAIL, ComplianceControlCategory.COMPLIANCE),
                control(5, ComplianceControlOutcome.PASS, ComplianceControlCategory.IDENTITY),
                control(5, ComplianceControlOutcome.NO_LICENSE, ComplianceControlCategory.DEVICES)));

        ComplianceScoreCalculation result = service.calculate(controls);

        // The category with only unscored outcomes has no entry; COMPLIANCE is declared after IDENTITY.
        assertThat(result.breakdownByCategory()).containsExactly(
                java.util.Map.entry("IDENTITY", 100), java.util.Map.entry("COMPLIANCE", 75));
        assertThat(result.scorePercentage()).isEqualTo(89);
    }

    @Test
    void calculate_uncategorizedControl_countsOnlyTowardsTheOverallScore() {
        ComplianceScoreCalculation result = service.calculate(List.of(
                control(10, ComplianceControlOutcome.FAIL, null), control(10, ComplianceControlOutcome.PASS, ComplianceControlCategory.DEVICES)));

        assertThat(result.scorePercentage()).isEqualTo(50);
        assertThat(result.breakdownByCategory()).containsOnly(java.util.Map.entry("DEVICES", 100));
    }
}
