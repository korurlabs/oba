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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.apps.kazan.compliance.enums.CompliancePolicyStatus;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One written policy in an organization's register, known by a key such as KPOL-07:
 * its title, owner role, text, status, review interval and the controls it backs.
 *
 * Bigger picture:
 * ISO/IEC 27001 asks for policies that are in force, owned and reviewed at planned
 * intervals. A draft is being written and has no review dates. An active policy is in
 * force and carries the day it was last reviewed and the day its next review is due,
 * derived from the interval. A retired policy is read-only and carries the day and the
 * reason it was withdrawn. The database checks that these dates and the reason are set
 * exactly in their status.
 *
 * Number and key come from the organization's policy counter and prefix in
 * {@link ComplianceSetting}, as for risks, and stay unique within the organization with
 * deleted rows included, so neither is ever handed out twice. The policy owns its
 * many-to-many links to controls; a control has no inverse side, and the policies of a
 * control are read through the policy list filtered by control. A policy is soft
 * deleted: the row and its links stay and every read leaves it out. It is deleted
 * through {@link com.korur.oba.dojo.repository.SoftDeleteRepository#deleteByIdWithoutRelations},
 * since a JPA delete would also remove its join rows.
 *
 * The version is Hibernate's optimistic lock. Every client write names the version it
 * read, and the write is refused with 409 when the stored version differs, so two admins
 * who edit the same policy cannot overwrite each other unseen. A change of the control
 * links bumps it too, since the policy owns the join rows.
 *
 * The members who created and last saved the policy are plain user ids, not relations,
 * as on {@link ComplianceRisk}: the policy domain never walks into the user domain. The
 * foreign keys stay in the database, which clears an id when its user is deleted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Entity
@Table(name = "compliance_policies", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class CompliancePolicy extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    // Organization that owns the policy, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Number within the organization from its policy counter; never reused, deleted rows included.
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    // Prefix, hyphen and number with at least two digits (KPOL-07), fixed at creation.
    @Column(name = "key", length = CompliancePolicyConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    // Short name of the policy; the database refuses a blank one.
    @Column(name = "title", length = CompliancePolicyConstant.TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // A role, never a person, so the register stays valid when someone changes role.
    @Column(name = "owner_role", length = CompliancePolicyConstant.OWNER_ROLE_MAX_LENGTH, nullable = false)
    private String ownerRole;

    // Markdown text of the policy, overwritten in place on edit; the database caps its length.
    @Column(name = "body", nullable = false, columnDefinition = "TEXT")
    private String body;

    // Months between two reviews, 1 to 36; a SMALLINT column, so the JDBC type is named for schema validation.
    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "review_interval_months", nullable = false)
    private int reviewIntervalMonths;

    // Day of the last review in UTC; set exactly while the policy is active.
    @Column(name = "last_reviewed_on", nullable = true)
    private LocalDate lastReviewedOn;

    // Day the next review is due, the last review plus the interval; set exactly while the policy is active.
    @Column(name = "next_review_on", nullable = true)
    private LocalDate nextReviewOn;

    // Day the policy was withdrawn; set exactly when it is retired.
    @Column(name = "retired_on", nullable = true)
    private LocalDate retiredOn;

    // Why the policy was withdrawn; set exactly when it is retired.
    @Column(name = "retired_reason", length = CompliancePolicyConstant.RETIRED_REASON_MAX_LENGTH, nullable = true)
    private String retiredReason;

    // Member who created the policy, as a plain user id; null once that user is deleted, which the foreign key's
    // ON DELETE SET NULL does.
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;

    // Member who last saved the policy, as a plain user id; null once that user is deleted.
    @Column(name = "updated_by_id", nullable = true)
    private UUID updatedById;

    // Optimistic locking counter, bumped by every write of the policy or of its control links, so a client that
    // edits an older version is refused instead of overwriting a newer change.
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // -------------Enums-----------//

    // Draft, active or retired; decides which writes the policy accepts and which dates it carries.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private CompliancePolicyStatus status;

    // -------------Relations-----------//

    // Controls of the organization the policy backs; no cascade, links stay on delete.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_policy_controls", schema = "kazan",
            joinColumns = @JoinColumn(name = "policy_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "control_id", nullable = false))
    private Set<ComplianceControl> controls = new HashSet<>();
}
