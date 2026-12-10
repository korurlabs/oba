package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;

/**
 * Purpose:
 * Tells whether the review of a risk is overdue: its next review was never planned or its day lies before today.
 *
 * Bigger picture:
 * ISO/IEC 27001 asks for risk assessment at planned intervals, so the register marks the risks whose planned review
 * has passed. Overdue is derived, never stored, and a review planned for today is not overdue yet. Today is the day
 * of {@link com.korur.oba.dojo.time.BusinessCalendar}, which the caller reads once per request. The risk list asks
 * the same question in the database through the reviewOverdue filter of
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceRiskSpecification#filterBy}; a change here
 * changes both.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Component
public class ComplianceRiskReviewOverdueRule {

    /**
     * Purpose:
     * Answers whether the risk's next review is missing or before today.
     *
     * Bigger picture:
     * Feeds the reviewOverdue flag of every register row and risk detail, so the clients show the server's answer
     * instead of computing their own day.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param risk  the risk
     * @param today the current business day
     * @return true when the risk was never reviewed or its next review day has passed
     */
    public boolean isReviewOverdue(ComplianceRisk risk, LocalDate today) {
        // A risk that was never reviewed has no planned review, so it is overdue.
        if (risk.getNextReviewOn() == null) {
            return true;
        }
        return risk.getNextReviewOn().isBefore(today);
    }
}
