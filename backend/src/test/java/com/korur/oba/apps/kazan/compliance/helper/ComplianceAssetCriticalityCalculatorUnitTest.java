package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * The criticality of an asset as the median of its three levels, whatever the
 * position of each level: every one of the 27 combinations of confidentiality,
 * integrity and availability.
 */
class ComplianceAssetCriticalityCalculatorUnitTest {

    private final ComplianceAssetCriticalityCalculator calculator = new ComplianceAssetCriticalityCalculator();

    @ParameterizedTest(name = "C={0}, I={1}, A={2} -> {3}")
    @CsvSource({
            "LOW, LOW, LOW, LOW",
            "LOW, LOW, MEDIUM, LOW",
            "LOW, LOW, HIGH, LOW",
            "LOW, MEDIUM, LOW, LOW",
            "LOW, MEDIUM, MEDIUM, MEDIUM",
            "LOW, MEDIUM, HIGH, MEDIUM",
            "LOW, HIGH, LOW, LOW",
            "LOW, HIGH, MEDIUM, MEDIUM",
            "LOW, HIGH, HIGH, HIGH",
            "MEDIUM, LOW, LOW, LOW",
            "MEDIUM, LOW, MEDIUM, MEDIUM",
            "MEDIUM, LOW, HIGH, MEDIUM",
            "MEDIUM, MEDIUM, LOW, MEDIUM",
            "MEDIUM, MEDIUM, MEDIUM, MEDIUM",
            "MEDIUM, MEDIUM, HIGH, MEDIUM",
            "MEDIUM, HIGH, LOW, MEDIUM",
            "MEDIUM, HIGH, MEDIUM, MEDIUM",
            "MEDIUM, HIGH, HIGH, HIGH",
            "HIGH, LOW, LOW, LOW",
            "HIGH, LOW, MEDIUM, MEDIUM",
            "HIGH, LOW, HIGH, HIGH",
            "HIGH, MEDIUM, LOW, MEDIUM",
            "HIGH, MEDIUM, MEDIUM, MEDIUM",
            "HIGH, MEDIUM, HIGH, HIGH",
            "HIGH, HIGH, LOW, HIGH",
            "HIGH, HIGH, MEDIUM, HIGH",
            "HIGH, HIGH, HIGH, HIGH"
    })
    void criticalityOf_everyCombination_isTheMedian(ComplianceAssetLevel confidentiality, ComplianceAssetLevel integrity,
                                                   ComplianceAssetLevel availability, ComplianceAssetLevel expected) {
        assertThat(calculator.criticalityOf(confidentiality, integrity, availability)).isEqualTo(expected);
    }

    @Test
    void criticalityOf_anUnsetLevel_isNull() {
        assertThat(calculator.criticalityOf(null, ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH)).isNull();
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, null, ComplianceAssetLevel.HIGH)).isNull();
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH, null)).isNull();
    }
}
