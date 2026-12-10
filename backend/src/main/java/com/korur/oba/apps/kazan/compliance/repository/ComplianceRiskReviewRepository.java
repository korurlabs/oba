package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRiskReview;

/**
 * Purpose:
 * Stores the reviews of the organization's risks and reads the review history of one risk.
 *
 * Bigger picture:
 * Reviews are append-only: the risk service saves new ones and nothing changes or deletes one, so this repository
 * offers no update or delete query. Every read takes the organization of the request, so a review of another
 * organization's risk reads as absent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Repository
public interface ComplianceRiskReviewRepository extends JpaRepository<ComplianceRiskReview, UUID> {

    /**
     * Purpose:
     * Reads the reviews of one risk of the organization with their reviewer ids, newest review day first, then
     * newest record first.
     *
     * Bigger picture:
     * Feeds the review history of the risk detail. The reviewer ids come in the same query through a fetch join, so
     * the history costs one query however many reviews it holds; the distinct keeps one review per row of the
     * answer, since a review with two reviewers joins to two rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param riskId the reviewed risk
     * @return the reviews with their reviewer ids, newest first; empty for a risk without reviews
     */
    @Query("""
            SELECT DISTINCT review
            FROM ComplianceRiskReview review
            LEFT JOIN FETCH review.reviewerIds
            WHERE review.organizationId = :organizationId AND review.riskId = :riskId
            ORDER BY review.reviewedOn DESC, review.createdAt DESC, review.id ASC
            """)
    List<ComplianceRiskReview> findReviewsOfRisk(@Param("organizationId") UUID organizationId,
                                                 @Param("riskId") UUID riskId);
}
