package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
 * Purpose:
 * Pins the status rules of a requirement and the readiness formula, table-driven.
 *
 * Bigger picture:
 * {@link ComplianceReadinessCalculator} turns control outcomes into the status a
 * Statement of Applicability shows and the readiness percentage of a framework. Both
 * numbers go in front of auditors, so every rule and the rounding are pinned here.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceReadinessCalculatorUnitTest {

    // The calculator has no dependencies, so the test uses a real instance.
    private final ComplianceReadinessCalculator calculator = new ComplianceReadinessCalculator();

    // Alias that keeps the outcome NOT_APPLICABLE apart from the requirement status of the same name.
    private static final ComplianceControlOutcome OUT_OF_SCOPE = ComplianceControlOutcome.NOT_APPLICABLE;

    /**
     * Purpose:
     * Supplies the status table: applicability, the outcomes of the linked controls, and the expected status.
     *
     * Bigger picture:
     * Each group of rows covers one status rule in the order the calculator applies them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the rows of the parameterized status test
     */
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

    @Nested
    @DisplayName("Deriving the status of a requirement from its controls")
    class Status {

        @ParameterizedTest(name = "applicable={0}, outcomes={1} gives {2}")
        @MethodSource("com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculatorUnitTest#statuses")
        @DisplayName("A requirement gets its status from the outcomes of its controls: not applicable wins, any failure or missing license is not implemented, all passed is implemented, a mix of passed and open is partial")
        void controlOutcomes_decideTheRequirementStatusInOrder(boolean applicable,
                List<ComplianceControlOutcome> outcomes, ComplianceRequirementStatus expectedStatus) {
            // Arrange
            // The organization set the requirement applicable or not, and its controls have these outcomes.

            // Act: the status of the requirement is derived.
            ComplianceRequirementStatus requirementStatus = calculator.status(applicable, outcomes);

            // Assert: the status is the one the rule table names for this row.
            assertThat(requirementStatus).isEqualTo(expectedStatus);
        }
    }

    /**
     * Purpose:
     * Builds a list of requirement statuses with the given count of each status.
     *
     * Bigger picture:
     * Lets the readiness tests state their input as counts, the way the readiness response reports them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param notApplicable the number of NOT_APPLICABLE statuses
     * @param implemented the number of IMPLEMENTED statuses
     * @param partiallyImplemented the number of PARTIALLY_IMPLEMENTED statuses
     * @param notImplemented the number of NOT_IMPLEMENTED statuses
     * @return the statuses in that order
     */
    private static List<ComplianceRequirementStatus> requirementsWith(int notApplicable, int implemented,
                                                                       int partiallyImplemented, int notImplemented) {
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

    @Nested
    @DisplayName("Calculating the readiness of a framework")
    class Readiness {

        @Test
        @DisplayName("Ten requirements with one not applicable give 56 percent readiness, counting each term of the formula")
        void workedExample_gives56Percent() {
            // Arrange
            // Ten requirements: 1 not applicable, 4 implemented, 2 partially, 3 not implemented.
            List<ComplianceRequirementStatus> statuses = requirementsWith(1, 4, 2, 3);

            // Act: the readiness of the framework is calculated.
            ComplianceReadinessResponse readiness = calculator.readiness(statuses);

            // Assert: the counts and the rounded percentage match the worked example.
            assertThat(readiness).isEqualTo(new ComplianceReadinessResponse(10, 9, 1, 4, 2, 3, 56));
        }

        @Test
        @DisplayName("A framework set entirely out of scope shows zero readiness without a division error")
        void everyRequirementNotApplicable_showsZeroReadiness() {
            // Arrange
            // Three requirements, all not applicable.
            List<ComplianceRequirementStatus> statuses = requirementsWith(3, 0, 0, 0);

            // Act: the readiness of the framework is calculated.
            ComplianceReadinessResponse readiness = calculator.readiness(statuses);

            // Assert: no requirement applies and readiness is zero.
            assertThat(readiness).isEqualTo(new ComplianceReadinessResponse(3, 0, 3, 0, 0, 0, 0));
        }

        @Test
        @DisplayName("A framework without requirements shows zero readiness without a division error")
        void noRequirements_showsZeroReadiness() {
            // Arrange
            // The framework has no requirements.
            List<ComplianceRequirementStatus> noStatuses = List.of();

            // Act: the readiness of the framework is calculated.
            ComplianceReadinessResponse readiness = calculator.readiness(noStatuses);

            // Assert: every count and the percentage are zero.
            assertThat(readiness).isEqualTo(new ComplianceReadinessResponse(0, 0, 0, 0, 0, 0, 0));
        }

        @Test
        @DisplayName("Requirements marked not applicable leave both the numerator and the denominator, so excluding one does not change readiness")
        void notApplicableRequirements_doNotChangeReadiness() {
            // Arrange
            // Five requirements are excluded and one is implemented.
            List<ComplianceRequirementStatus> statuses = requirementsWith(5, 1, 0, 0);

            // Act: the readiness of the framework is calculated.
            ComplianceReadinessResponse readiness = calculator.readiness(statuses);

            // Assert: the one applicable requirement is done, so readiness is full.
            assertThat(readiness.readinessPercentage()).isEqualTo(100);
        }

        @Test
        @DisplayName("A not implemented requirement stays in the denominator, so open work lowers readiness")
        void notImplementedRequirement_lowersReadiness() {
            // Arrange
            // One requirement is implemented and one is not implemented.
            List<ComplianceRequirementStatus> statuses = requirementsWith(0, 1, 0, 1);

            // Act: the readiness of the framework is calculated.
            ComplianceReadinessResponse readiness = calculator.readiness(statuses);

            // Assert: half of the applicable requirements are done.
            assertThat(readiness.readinessPercentage()).isEqualTo(50);
        }

        @Test
        @DisplayName("The readiness percentage rounds half up, because partial requirements count half and halves occur")
        void percentageWithAHalf_roundsUp() {
            // Arrange
            // One partially implemented requirement of four applicable ones gives 12.5 percent.
            List<ComplianceRequirementStatus> statuses = requirementsWith(0, 0, 1, 3);

            // Act: the readiness of the framework is calculated.
            ComplianceReadinessResponse readiness = calculator.readiness(statuses);

            // Assert: 12.5 is shown as 13.
            assertThat(readiness.readinessPercentage()).isEqualTo(13);
        }
    }
}
