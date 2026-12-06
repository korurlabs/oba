package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;

/**
 * Purpose:
 * Pins the criticality of an asset as the median of its three levels, whatever the
 * position of each level: every one of the 27 combinations of confidentiality,
 * integrity and availability.
 *
 * Bigger picture:
 * The criticality ranks assets in the asset register, so one level placed in another
 * position must never change it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceAssetCriticalityCalculatorUnitTest {

    // The calculator has no dependencies, so the test builds it directly.
    private final ComplianceAssetCriticalityCalculator calculator = new ComplianceAssetCriticalityCalculator();

    /**
     * Purpose:
     * Checks that every combination of the three levels yields their median.
     *
     * Bigger picture:
     * The full table leaves no combination to an untested branch of the calculator.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param confidentiality the confidentiality level of the asset
     * @param integrity the integrity level of the asset
     * @param availability the availability level of the asset
     * @param expected the median the calculator must return
     */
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
    void criticalityOf_everyCombination_isTheMedian(ComplianceAssetLevel confidentiality,
                                                   ComplianceAssetLevel integrity,
                                                   ComplianceAssetLevel availability,
                                                   ComplianceAssetLevel expected) {
        assertThat(calculator.criticalityOf(confidentiality, integrity, availability)).isEqualTo(expected);
    }

    /**
     * Purpose:
     * Checks that the criticality is null while any of the three levels is unset, whichever it is.
     *
     * Bigger picture:
     * Without all three levels there is no median, so the asset shows no criticality instead of a guessed one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void criticalityOf_anUnsetLevel_isNull() {
        assertThat(calculator.criticalityOf(null, ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH)).isNull();
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, null, ComplianceAssetLevel.HIGH)).isNull();
        assertThat(calculator.criticalityOf(ComplianceAssetLevel.HIGH, ComplianceAssetLevel.HIGH, null)).isNull();
    }
}
