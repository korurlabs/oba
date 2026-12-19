package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

// 3. Java SDK
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One written policy in an organization's register, known by a key such as KPOL-07:
 * its title, owner role, text and the controls it backs.
 *
 * Bigger picture:
 * ISO/IEC 27001 asks for policies that are in force and owned. A policy that exists is
 * in force from its creation; a policy that is no longer in force is soft deleted.
 *
 * Number and key come from the organization's policy counter and prefix in
 * {@link com.korur.oba.shrine.keysequence.entity.KeySequence}, as for risks, and stay unique
 * within the organization with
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
 * @updated 2026-12-19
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

    // Member accountable for the policy, as a plain user id with no relation to the user. The validator checks that a
    // new owner is an active member of the organization; a policy whose owner left keeps the id until it is reassigned.
    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    // Markdown text of the policy, overwritten in place on edit; the database caps its length.
    @Column(name = "body", nullable = false, columnDefinition = "TEXT")
    private String body;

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

    // -------------Relations-----------//

    // Controls of the organization the policy backs; no cascade, links stay on delete.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_policy_controls", schema = "kazan",
            joinColumns = @JoinColumn(name = "policy_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "control_id", nullable = false))
    private Set<ComplianceControl> controls = new HashSet<>();
}
