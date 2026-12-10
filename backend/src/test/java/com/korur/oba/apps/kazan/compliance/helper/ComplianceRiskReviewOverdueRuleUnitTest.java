package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.LocalDate;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;

/**
 * Purpose:
 * Pins when the review of a risk is overdue: when its next review was never planned or lies before today.
 *
 * Bigger picture:
 * The register filter applies the same rule in the database, so a row and the filter never disagree about a risk.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
class ComplianceRiskReviewOverdueRuleUnitTest {

    // The business day the rule is asked on.
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

    // The rule has no dependencies, so the test builds it directly.
    private final ComplianceRiskReviewOverdueRule overdueRule = new ComplianceRiskReviewOverdueRule();

    @Nested
    @DisplayName("Telling whether the review of a risk is overdue")
    class IsReviewOverdue {

        @Test
        @DisplayName("A risk never reviewed is overdue")
        void neverReviewed_isOverdue() {
            // Arrange: a risk without a planned review.
            ComplianceRisk risk = ComplianceRisk.builder().build();

            // Act: the rule is asked about the risk.
            boolean overdue = overdueRule.isReviewOverdue(risk, TODAY);

            // Assert: the risk is overdue.
            assertThat(overdue).isTrue();
        }

        @Test
        @DisplayName("A risk whose next review was yesterday is overdue")
        void dueYesterday_isOverdue() {
            // Arrange: a risk planned for review the day before.
            ComplianceRisk risk = ComplianceRisk.builder().nextReviewOn(TODAY.minusDays(1)).build();

            // Act: the rule is asked about the risk.
            boolean overdue = overdueRule.isReviewOverdue(risk, TODAY);

            // Assert: the risk is overdue.
            assertThat(overdue).isTrue();
        }

        @Test
        @DisplayName("A risk due for review today is not overdue yet")
        void dueToday_isNotOverdue() {
            // Arrange: a risk planned for review today.
            ComplianceRisk risk = ComplianceRisk.builder().nextReviewOn(TODAY).build();

            // Act: the rule is asked about the risk.
            boolean overdue = overdueRule.isReviewOverdue(risk, TODAY);

            // Assert: the risk is not overdue.
            assertThat(overdue).isFalse();
        }
    }
}
