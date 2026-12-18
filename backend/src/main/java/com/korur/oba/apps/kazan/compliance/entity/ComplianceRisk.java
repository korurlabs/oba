package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.generator.EventType;

// 3. Java SDK
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One risk in an organization's register, known by a key such as KRSK-07: a
 * scenario on one or more assets, assessed before the organization's own controls.
 *
 * Bigger picture:
 * The score is a generated column, likelihood x impact, which Hibernate reads back
 * after every insert and update and never writes; its level is derived through the
 * risk level calculator. Number and key come from the organization's risk counter
 * and prefix in {@link com.korur.oba.shrine.keysequence.entity.KeySequence}, as for controls,
 * and stay unique within
 * the organization with deleted rows included, so neither is ever handed out twice.
 * The risk owns its many-to-many links to assets, controls and vulnerabilities.
 * A risk is treated by the organization's own controls, as risk treatment chooses
 * them; the Annex A requirements of the risk are never stored on it but follow from
 * the requirements those controls meet.
 * A risk is soft deleted, as a {@link Vulnerability} is: the row and its links stay
 * and every read leaves it out. It is deleted through
 * {@link com.korur.oba.dojo.repository.SoftDeleteRepository#deleteByIdWithoutRelations},
 * since a JPA delete would also remove its join rows.
 *
 * The version is Hibernate's optimistic lock. Every client write names the version
 * it read, from {@link #getVersion()}, and the write is refused with 409 when the
 * stored version differs, so two admins who edit the same risk cannot overwrite
 * each other unseen. A change of a link set bumps it too, since the risk owns the join
 * rows.
 *
 * The reviews of a risk are rows of {@link ComplianceRiskReview}, which name the risk by its id; the risk keeps
 * only the dates of its last and next review, so the register can sort and filter by them.
 *
 * The risk is approved only by its owner, who is the approver ISO/IEC 27001 6.1.3 f) asks for; the approver is
 * kept as a plain user id beside the approval day.
 *
 * The members who created and last saved the risk are plain user ids, not relations,
 * as in {@link com.korur.oba.apps.kalkan.page.entity.KalkanPage}: the risk domain never
 * walks into the user domain, and a response that shows a name loads the users of a
 * whole page in one call through
 * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds}.
 * The foreign keys stay in the database, which clears an id when its user is deleted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-17
 */
@Entity
@Table(name = "compliance_risks", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceRisk extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    // Organization that owns the risk, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Number within the organization from its risk counter; never reused, deleted rows included.
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    // Prefix, hyphen and number with at least two digits (KRSK-07), fixed at creation.
    @Column(name = "key", length = ComplianceRiskConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    // Short name of the scenario; the database refuses a blank one.
    @Column(name = "title", length = ComplianceRiskConstant.TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // Free text, such as "Access control".
    @Column(name = "category", length = ComplianceRiskConstant.CATEGORY_MAX_LENGTH, nullable = true)
    private String category;

    // Markdown: summary, scenario and findings.
    @Column(name = "description", length = ComplianceRiskConstant.TEXT_MAX_LENGTH, nullable = true)
    private String description;

    // Member who owns the risk, as a plain user id: the person who approves its treatment plan and accepts its
    // residual risk. The validator checks that a new owner is an active member of the organization; the name and
    // the position the register shows come from the identity and organization domains' query services.
    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    // From 1 to 5; the database checks the range.
    @Column(name = "likelihood", nullable = false)
    private int likelihood;

    // From 1 to 5; the database checks the range.
    @Column(name = "impact", nullable = false)
    private int impact;

    // Likelihood x impact, computed by the database and read back after each write.
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Setter(AccessLevel.NONE)
    @Column(name = "score", nullable = false, insertable = false, updatable = false)
    private int score;

    // Markdown: what is done, by whom, and the actions table.
    @Column(name = "treatment_plan", length = ComplianceRiskConstant.TEXT_MAX_LENGTH, nullable = true)
    private String treatmentPlan;

    // Member who approved the risk, as a plain user id: always the risk owner at the moment of the approval, since
    // ISO/IEC 27001 6.1.3 f) asks the owner to approve the treatment plan and accept the residual risk. Set by the
    // owner's approval and kept when a change sends the risk back to IN_REVIEW; null for a draft and for an
    // approval from before the owner approved risks. No foreign key: an approval is an audit record and keeps the
    // id after the member leaves.
    @Column(name = "approved_by_id", nullable = true)
    private UUID approvedById;

    // Required for the treatment ACCEPTANCE; kept when the treatment changes.
    @Column(name = "acceptance_justification", length = ComplianceRiskConstant.ACCEPTANCE_JUSTIFICATION_MAX_LENGTH,
            nullable = true)
    private String acceptanceJustification;

    // Day of the owner's last approval; kept when a change sends the risk back to IN_REVIEW. The database checks it.
    @Column(name = "approved_on", nullable = true)
    private LocalDate approvedOn;

    // Day of the last review by the risk owners; null until the first review.
    @Column(name = "last_reviewed_on", nullable = true)
    private LocalDate lastReviewedOn;

    // Day the owners planned the next review for; null until the first review, which the register lists as overdue.
    @Column(name = "next_review_on", nullable = true)
    private LocalDate nextReviewOn;

    // Member who created the risk, as a plain user id; null once that user is deleted, which the foreign key's
    // ON DELETE SET NULL does. The name for a response comes from the user domain's query service.
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;

    // Member who last saved the risk, as a plain user id; null once that user is deleted. The detail shows this
    // member's name, loaded through the user domain's query service.
    @Column(name = "updated_by_id", nullable = true)
    private UUID updatedById;

    // Optimistic locking counter, bumped by every write of the risk or of its links, so a client that edits an
    // older version is refused instead of overwriting a newer change.
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // -------------Enums-----------//

    // How the organization answers the risk.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "treatment", nullable = false)
    private ComplianceRiskTreatment treatment;

    // Null until the residual risk is assessed.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "residual_level", nullable = true)
    private ComplianceRiskLevel residualLevel;

    // Where the treatment stands; independent of the treatment option.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private ComplianceRiskStatus status;

    // Draft, under review or approved; only the owner's approval sets APPROVED, and a change of the assessment of an
    // approved risk sets IN_REVIEW.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "approval", nullable = false)
    private ComplianceRiskApproval approval;

    // -------------Relations-----------//

    // Assets of the organization the risk is a scenario on, at least one; no cascade, links stay on delete.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_risk_assets", schema = "kazan",
            joinColumns = @JoinColumn(name = "risk_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "asset_id", nullable = false))
    private Set<ComplianceAsset> assets = new HashSet<>();

    // Controls of the organization chosen to treat the risk; no cascade, links stay on delete.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_risk_controls", schema = "kazan",
            joinColumns = @JoinColumn(name = "risk_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "control_id", nullable = false))
    private Set<ComplianceControl> controls = new HashSet<>();

    // Vulnerabilities of the organization that make the risk more likely; no cascade, links stay on delete.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_risk_vulnerabilities", schema = "kazan",
            joinColumns = @JoinColumn(name = "risk_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "vulnerability_id", nullable = false))
    private Set<Vulnerability> vulnerabilities = new HashSet<>();
}
