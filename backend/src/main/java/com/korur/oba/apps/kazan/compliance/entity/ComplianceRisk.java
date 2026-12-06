package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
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
import com.korur.oba.shrine.identity.entity.User;

/**
 * Entity representing one risk in an organization's register, known by a key such
 * as RSK-07: a scenario on one or more assets, assessed before the organization's
 * own controls.
 *
 * The score is a generated column, likelihood x impact, which Hibernate reads back
 * after every insert and update and never writes; its level is derived through
 * the risk level calculator. Number and key come from the
 * organization's risk counter and prefix in {@link ComplianceSetting}, as for
 * controls. The risk owns its many-to-many links to assets, requirements and
 * vulnerabilities. Deleting a risk soft deletes it (deleted = true), so the register
 * keeps its history; the service removes its links.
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

    /**
     * Organization that owns the risk, set once on create from the request's checked
     * organization and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    /**
     * Key as prefix, hyphen and number with at least two digits (RSK-07), fixed at creation.
     */
    @Column(name = "key", length = ComplianceRiskConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    @Column(name = "title", length = ComplianceRiskConstant.TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // Free text, such as "Access control".
    @Column(name = "category", length = ComplianceRiskConstant.CATEGORY_MAX_LENGTH, nullable = true)
    private String category;

    // Markdown: summary, scenario and findings.
    @Column(name = "description", length = ComplianceRiskConstant.TEXT_MAX_LENGTH, nullable = true)
    private String description;

    // A role, never a person.
    @Column(name = "owner_role", length = ComplianceRiskConstant.OWNER_ROLE_MAX_LENGTH, nullable = false)
    private String ownerRole;

    // From 1 to 5; the database checks the range.
    @Column(name = "likelihood", nullable = false)
    private int likelihood;

    // From 1 to 5; the database checks the range.
    @Column(name = "impact", nullable = false)
    private int impact;

    /**
     * Likelihood x impact, computed by the database and read back after each write.
     */
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Setter(AccessLevel.NONE)
    @Column(name = "score", nullable = false, insertable = false, updatable = false)
    private int score;

    // Markdown: what is done, by whom, and the actions table.
    @Column(name = "treatment_plan", length = ComplianceRiskConstant.TEXT_MAX_LENGTH, nullable = true)
    private String treatmentPlan;

    // The approvers with their roles, as text; set exactly when the risk is approved.
    @Column(name = "approved_by", length = ComplianceRiskConstant.APPROVED_BY_MAX_LENGTH, nullable = true)
    private String approvedBy;

    // Required for the treatment ACCEPTANCE; kept when the treatment changes.
    @Column(name = "acceptance_justification", length = ComplianceRiskConstant.ACCEPTANCE_JUSTIFICATION_MAX_LENGTH,
            nullable = true)
    private String acceptanceJustification;

    // Set exactly when the risk is approved; the database checks it.
    @Column(name = "approved_on", nullable = true)
    private LocalDate approvedOn;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "treatment", nullable = false)
    private ComplianceRiskTreatment treatment;

    // Null until the residual risk is assessed.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "residual_level", nullable = true)
    private ComplianceRiskLevel residualLevel;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private ComplianceRiskStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "approval", nullable = false)
    private ComplianceRiskApproval approval;

    // -------------Relations-----------//

    /**
     * Member who created the risk; null once that user is deleted.
     *
     * No cascade -- user lifecycle is independent of the risk.
     *
     * Fetch: EAGER, as for the other user references in kazan.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "created_by_id", nullable = true, updatable = false)
    private User createdBy;

    /**
     * Member who last saved the risk; null once that user is deleted.
     *
     * No cascade -- user lifecycle is independent of the risk.
     *
     * Fetch: EAGER, as for the other user references in kazan.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "updated_by_id", nullable = true)
    private User updatedBy;

    /**
     * Assets of the organization the risk is a scenario on; at least one, which the
     * service checks.
     *
     * Unidirectional: the other side reads its owners through repository queries.
     * Cascade PERSIST and MERGE only, as for independent peers; never REMOVE.
     */
    @Builder.Default
    @ManyToMany(cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinTable(name = "compliance_risk_assets", schema = "kazan",
            joinColumns = @JoinColumn(name = "risk_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "asset_id", nullable = false))
    private Set<ComplianceAsset> assets = new HashSet<>();

    /**
     * Requirements of any framework the risk relates to; global seed data.
     *
     * Unidirectional: the other side reads its owners through repository queries.
     * Cascade PERSIST and MERGE only, as for independent peers; never REMOVE.
     */
    @Builder.Default
    @ManyToMany(cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinTable(name = "compliance_risk_requirements", schema = "kazan",
            joinColumns = @JoinColumn(name = "risk_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "requirement_id", nullable = false))
    private Set<ComplianceRequirement> requirements = new HashSet<>();

    /**
     * Vulnerabilities of the organization that make the risk more likely.
     *
     * Unidirectional: the other side reads its owners through repository queries.
     * Cascade PERSIST and MERGE only, as for independent peers; never REMOVE.
     */
    @Builder.Default
    @ManyToMany(cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinTable(name = "compliance_risk_vulnerabilities", schema = "kazan",
            joinColumns = @JoinColumn(name = "risk_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "vulnerability_id", nullable = false))
    private Set<Vulnerability> vulnerabilities = new HashSet<>();
}
