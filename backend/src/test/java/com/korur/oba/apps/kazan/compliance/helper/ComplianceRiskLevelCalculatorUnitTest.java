package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;

/**
 * Purpose:
 * Pins the level of a risk score at every range boundary, and the refusal of a score outside 1 to 25.
 *
 * Bigger picture:
 * A risk score is likelihood times impact on two 1 to 5 scales, so the boundaries are where a wrong comparison would
 * move a risk into another level and change its treatment priority.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceRiskLevelCalculatorUnitTest {

    // The calculator has no dependencies, so the test builds it directly.
    private final ComplianceRiskLevelCalculator calculator = new ComplianceRiskLevelCalculator();

    /**
     * Purpose:
     * Checks the lowest and highest score of each level.
     *
     * Bigger picture:
     * Both ends of every range are pinned, so an off-by-one in any band fails here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Checks that a score below 1 or above 25 is refused.
     *
     * Bigger picture:
     * Such a score cannot come from the two 1 to 5 scales, so it signals a programming error rather than a level.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void levelOf_outsideOneToTwentyFive_isRefused() {
        assertThatThrownBy(() -> calculator.levelOf(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.levelOf(26)).isInstanceOf(IllegalArgumentException.class);
    }
}
