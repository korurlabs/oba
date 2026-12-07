package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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

    @Nested
    @DisplayName("Ranking an asset by its confidentiality, integrity and availability")
    class CriticalityOf {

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
        @DisplayName("An asset is as critical as the median of its three levels, whichever position each level holds")
        void everyCombinationOfLevels_isRankedAtTheirMedian(ComplianceAssetLevel confidentiality,
                                                            ComplianceAssetLevel integrity,
                                                            ComplianceAssetLevel availability,
                                                            ComplianceAssetLevel expectedCriticality) {
            // Arrange: the row of the table gives the asset's three levels.

            // Act: the register ranks the asset.
            ComplianceAssetLevel criticality = calculator.criticalityOf(confidentiality, integrity, availability);

            // Assert: the asset is ranked at the median of its levels.
            assertThat(criticality).isEqualTo(expectedCriticality);
        }

        @Test
        @DisplayName("An asset with any of its three levels unset shows no criticality, whichever level it is")
        void anUnsetLevel_leavesTheAssetUnranked() {
            // Arrange: each call leaves one other level unset.

            // Act: the register ranks the asset with confidentiality, integrity or availability unset.
            ComplianceAssetLevel withoutConfidentiality = calculator.criticalityOf(null, ComplianceAssetLevel.HIGH,
                    ComplianceAssetLevel.HIGH);
            ComplianceAssetLevel withoutIntegrity = calculator.criticalityOf(ComplianceAssetLevel.HIGH, null,
                    ComplianceAssetLevel.HIGH);
            ComplianceAssetLevel withoutAvailability = calculator.criticalityOf(ComplianceAssetLevel.HIGH,
                    ComplianceAssetLevel.HIGH, null);

            // Assert: without all three levels there is no median, so no criticality is guessed.
            assertThat(withoutConfidentiality).isNull();
            assertThat(withoutIntegrity).isNull();
            assertThat(withoutAvailability).isNull();
        }
    }
}
