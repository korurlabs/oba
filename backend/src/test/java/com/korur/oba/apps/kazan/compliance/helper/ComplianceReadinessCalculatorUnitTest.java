package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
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

    /**
     * Purpose:
     * Checks that each row of the status table yields its expected requirement status.
     *
     * Bigger picture:
     * The derived status is never stored, so this rule set is the only source of the
     * status every requirement list shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param applicable whether the organization set the requirement as applicable
     * @param outcomes the outcomes of the controls linked to the requirement
     * @param expected the status the requirement must get
     */
    @ParameterizedTest
    @MethodSource("statuses")
    void status_followsTheRulesInOrder(boolean applicable, List<ComplianceControlOutcome> outcomes,
                                       ComplianceRequirementStatus expected) {
        assertThat(calculator.status(applicable, outcomes)).isEqualTo(expected);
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
    private static List<ComplianceRequirementStatus> of(int notApplicable, int implemented, int partiallyImplemented,
                                                        int notImplemented) {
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

    /**
     * Purpose:
     * Checks the worked example: ten requirements with one not applicable give 56 percent readiness.
     *
     * Bigger picture:
     * It walks every term of the formula at once: the excluded requirement, the half
     * weight of partial implementation and the rounding, so the response must match it exactly.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void readiness_workedExample_is56() {
        // Ten requirements: 1 not applicable, 4 implemented, 2 partially, 3 not implemented.
        ComplianceReadinessResponse readiness = calculator.readiness(of(1, 4, 2, 3));

        assertThat(readiness).isEqualTo(new ComplianceReadinessResponse(10, 9, 1, 4, 2, 3, 56));
    }

    /**
     * Purpose:
     * Checks that readiness is zero, without a division error, when no requirement applies or the list is empty.
     *
     * Bigger picture:
     * A new organization or a framework set entirely out of scope must still show a readiness value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void readiness_zeroApplicable_isZeroWithApplicableCountZero() {
        assertThat(calculator.readiness(of(3, 0, 0, 0)))
                .isEqualTo(new ComplianceReadinessResponse(3, 0, 3, 0, 0, 0, 0));
        assertThat(calculator.readiness(List.of()))
                .isEqualTo(new ComplianceReadinessResponse(0, 0, 0, 0, 0, 0, 0));
    }

    /**
     * Purpose:
     * Checks that not applicable requirements leave both the numerator and the denominator.
     *
     * Bigger picture:
     * Excluding a requirement in the Statement of Applicability must not lower or raise readiness.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void readiness_notApplicableLeavesBothSides() {
        assertThat(calculator.readiness(of(5, 1, 0, 0)).readinessPercentage()).isEqualTo(100);
    }

    /**
     * Purpose:
     * Checks that a not implemented requirement counts in the denominator.
     *
     * Bigger picture:
     * Open work must lower readiness, otherwise the percentage would overstate certification readiness.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void readiness_notImplementedStaysInTheDenominator() {
        assertThat(calculator.readiness(of(0, 1, 0, 1)).readinessPercentage()).isEqualTo(50);
    }

    /**
     * Purpose:
     * Checks that the readiness percentage rounds half up.
     *
     * Bigger picture:
     * Partially implemented requirements count half, so halves occur and the rounding must be fixed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void readiness_roundsHalfUp() {
        // One partially implemented of four: 12.5 -> 13.
        assertThat(calculator.readiness(of(0, 0, 1, 3)).readinessPercentage()).isEqualTo(13);
    }
}
