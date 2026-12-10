package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskReviewOutcome;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * One review of a risk by its owners: the day, the outcome, a note, the members who took part and the day of the
 * next review.
 *
 * Bigger picture:
 * ISO/IEC 27001 asks for a dated record that the risk owners approved the treatment plan and accepted the residual
 * risk, and for risk assessment at planned intervals. A review is that record. Reviews are append-only: no endpoint
 * changes or deletes one, and a correction is a new review. The review names its risk by id rather than through a
 * relation, as the risk's own creator and editor ids do, so reading the history of a risk never joins the soft
 * deleted risk table. The reviewers are plain user ids in kazan.compliance_risk_review_reviewers; their names come
 * from the identity domain's query service when a response is built. The database deletes the reviews of a risk row
 * with it, which only an organization delete does, since risks are soft deleted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Entity
@Table(name = "compliance_risk_reviews", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceRiskReview extends BaseEntity {

    // -------------Atts-----------//

    // Organization that owns the reviewed risk, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // The reviewed risk, by id.
    @Column(name = "risk_id", nullable = false, updatable = false)
    private UUID riskId;

    // Day of the review; not after today on the business calendar.
    @Column(name = "reviewed_on", nullable = false, updatable = false)
    private LocalDate reviewedOn;

    // What the owners decided, stripped; never blank.
    @Column(name = "note", length = ComplianceRiskConstant.REVIEW_NOTE_MAX_LENGTH, nullable = false,
            updatable = false)
    private String note;

    // Day the owners planned the next review for; after the review day, at most 24 months after it.
    @Column(name = "next_review_on", nullable = false, updatable = false)
    private LocalDate nextReviewOn;

    // Member who recorded the review, as a plain user id; kept after the user leaves, since a review is an audit
    // record.
    @Column(name = "created_by_id", nullable = false, updatable = false)
    private UUID createdById;

    // -------------Enums-----------//

    // What the owners decided; an approval or acceptance approves the risk on the review day.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "outcome", nullable = false, updatable = false)
    private ComplianceRiskReviewOutcome outcome;

    // -------------Relations-----------//

    // Members who took part in the review, as plain user ids; at least one, written once with the review.
    @Builder.Default
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "compliance_risk_review_reviewers", schema = "kazan",
            joinColumns = @JoinColumn(name = "review_id", nullable = false))
    @Column(name = "user_id", nullable = false)
    private Set<UUID> reviewerIds = new LinkedHashSet<>();
}
