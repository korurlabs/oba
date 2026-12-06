package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * The criticality of an asset as the median of its three levels, whatever the
 * position of each level.
 */
class ComplianceAssetCriticalityCalculatorUnitTest {

    private final ComplianceAssetCriticalityCalculator calculator = new ComplianceAssetCriticalityCalculator();

    @Test
    void criticalityOf_threeEqualLevels_isThatLevel() {
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH,
                ComplianceAssetLevel.HIGH)).isEqualTo(ComplianceAssetLevel.HIGH);
    }

    @Test
    void criticalityOf_oneHighAspect_doesNotRaiseTheCriticality() {
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, ComplianceAssetLevel.LOW,
                ComplianceAssetLevel.LOW)).isEqualTo(ComplianceAssetLevel.LOW);
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.LOW, ComplianceAssetLevel.LOW,
                ComplianceAssetLevel.HIGH)).isEqualTo(ComplianceAssetLevel.LOW);
    }

    @Test
    void criticalityOf_twoHighAspects_isHighWhateverTheirPosition() {
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH,
                ComplianceAssetLevel.LOW)).isEqualTo(ComplianceAssetLevel.HIGH);
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, ComplianceAssetLevel.LOW,
                ComplianceAssetLevel.HIGH)).isEqualTo(ComplianceAssetLevel.HIGH);
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.LOW, ComplianceAssetLevel.HIGH,
                ComplianceAssetLevel.HIGH)).isEqualTo(ComplianceAssetLevel.HIGH);
    }

    @Test
    void criticalityOf_threeDifferentLevels_isTheMiddleOne() {
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, ComplianceAssetLevel.MEDIUM,
                ComplianceAssetLevel.LOW)).isEqualTo(ComplianceAssetLevel.MEDIUM);
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.LOW, ComplianceAssetLevel.HIGH,
                ComplianceAssetLevel.MEDIUM)).isEqualTo(ComplianceAssetLevel.MEDIUM);
    }

    @Test
    void criticalityOf_anUnsetLevel_isNull() {
        assertThat(calculator.criticalityOf(null, ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH)).isNull();
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, null, ComplianceAssetLevel.HIGH)).isNull();
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH, null)).isNull();
    }
}
