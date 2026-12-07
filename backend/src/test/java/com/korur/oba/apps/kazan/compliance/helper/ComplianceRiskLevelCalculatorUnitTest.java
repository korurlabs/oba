package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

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
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRiskLevelCalculatorUnitTest {

    // Receives the log line of a score outside every level.
    @Mock
    private LoggingService loggingService;

    // The calculator under test.
    private ComplianceRiskLevelCalculator calculator;

    /**
     * Purpose:
     * Builds the calculator with its mocked logging.
     *
     * Bigger picture:
     * The calculator reads only the level ranges, so logging is its one dependency.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @BeforeEach
    void setUp() {
        calculator = new ComplianceRiskLevelCalculator(loggingService);
    }

    @Nested
    @DisplayName("Deriving the level of a risk from its score")
    class LevelOf {

        @ParameterizedTest(name = "score {0} is {1}")
        @CsvSource({"1, LOW", "5, LOW", "6, MEDIUM", "10, MEDIUM", "11, HIGH", "15, HIGH", "16, CRITICAL",
                "25, CRITICAL"})
        @DisplayName("The lowest and highest score of each range get that range's level, so an off-by-one in any band fails")
        void rangeBoundary_getsItsLevel(int score, ComplianceRiskLevel expectedLevel) {
            // Arrange: the score lies on the edge of a level's range.

            // Act: the register shows the risk's level.
            ComplianceRiskLevel riskLevel = calculator.levelOf(score);

            // Assert: the edge belongs to its own range.
            assertThat(riskLevel).isEqualTo(expectedLevel);
        }

        @ParameterizedTest(name = "score {0} is refused")
        @ValueSource(ints = {0, 26})
        @DisplayName("A score below 1 or above 25 cannot come from two 1 to 5 scales, so it is refused as an internal error instead of shown as a level")
        void scoreOutsideOneToTwentyFive_isRefusedAsAnInternalError(int score) {
            // Arrange: the score lies just outside the 1 to 25 range.

            // Act and Assert: the calculation is refused with the unreachable-code-path error.
            assertThatThrownBy(() -> calculator.levelOf(score))
                    .isInstanceOf(InternalServerErrorException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionInternalError.UNREACHABLE_CODE_PATH.getCode());
        }
    }
}
