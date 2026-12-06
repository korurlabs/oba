package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;

/**
 * The level of a risk score at every range boundary, and the refusal of a score
 * outside 1 to 25.
 */
class ComplianceRiskLevelCalculatorUnitTest {

    private final ComplianceRiskLevelCalculator calculator = new ComplianceRiskLevelCalculator();

    @Test
    void levelOf_rangeBoundaries_mapToTheirLevels() {
        assertThat(calculator.levelOf(1)).isEqualTo(ComplianceRiskLevel.LOW);
        assertThat(calculator.levelOf(5)).isEqualTo(ComplianceRiskLevel.LOW);
        assertThat(calculator.levelOf(6)).isEqualTo(ComplianceRiskLevel.MEDIUM);
        assertThat(calculator.levelOf(10)).isEqualTo(ComplianceRiskLevel.MEDIUM);
        assertThat(calculator.levelOf(11)).isEqualTo(ComplianceRiskLevel.HIGH);
        assertThat(calculator.levelOf(15)).isEqualTo(ComplianceRiskLevel.HIGH);
        assertThat(calculator.levelOf(16)).isEqualTo(ComplianceRiskLevel.CRITICAL);
        assertThat(calculator.levelOf(25)).isEqualTo(ComplianceRiskLevel.CRITICAL);
    }

    @Test
    void levelOf_outsideOneToTwentyFive_isRefused() {
        assertThatThrownBy(() -> calculator.levelOf(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.levelOf(26)).isInstanceOf(IllegalArgumentException.class);
    }
}
