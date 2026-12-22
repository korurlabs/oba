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
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One piece of evidence of an organization, known by a key such as KEVD-07: proof
 * that its controls work.
 *
 * Bigger picture:
 * The type names the one source of the evidence: the matching source column is set
 * and the others are null, which the database checks. A FILE item has no source
 * column; its files are shrine attachments with entity type EVIDENCE. Number and key
 * come from the organization's evidence counter and prefix in
 * {@link com.korur.oba.shrine.keysequence.entity.KeySequence}, as for controls, and stay unique within the
 * organization with deleted rows included, so neither is ever handed out twice. The
 * evidence owns its links to controls. Evidence is soft deleted, as a
 * {@link com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability} is: the row and
 * its control links stay and every read leaves it out. It is deleted through
 * {@link com.korur.oba.dojo.repository.SoftDeleteRepository#deleteByIdWithoutRelations},
 * since a JPA delete would also remove its join rows.
 *
 * Every single reference is a plain id, not a relation, as in
 * {@link com.korur.oba.apps.kalkan.page.entity.KalkanPage}: the members who created,
 * last saved and collected the evidence, and the source pull request share, ticket or
 * backup run. The evidence domain never walks into those domains; a response that
 * shows a member's name loads the users of a whole page in one call through
 * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds},
 * and the source is checked to exist in the organization through its own domain's
 * query service before it is stored. The foreign keys stay in the database: a user id
 * is cleared when its user is deleted, and a source that evidence names cannot be
 * deleted.
 * The version is Hibernate's optimistic lock. Every client write names the version
 * it read, from {@link #getVersion()}, and the write is refused with 409 when the
 * stored version differs, so two admins who edit the same evidence item or its
 * control links cannot overwrite each other unseen.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-22
 */
@Entity
@Table(name = "compliance_evidence", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceEvidence extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    // Organization that owns the evidence, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Number within the organization from its evidence counter; never reused, deleted rows included.
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    // Prefix, hyphen and number with at least two digits (KEVD-07), fixed at creation.
    @Column(name = "key", length = ComplianceEvidenceConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    // What the evidence shows; the database refuses a blank one.
    @Column(name = "title", length = ComplianceEvidenceConstant.TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // Markdown: what the evidence proves.
    @Column(name = "description", length = ComplianceEvidenceConstant.DESCRIPTION_MAX_LENGTH, nullable = true)
    private String description;

    // Day the evidence was collected.
    @Column(name = "collected_at", nullable = false)
    private LocalDate collectedAt;

    // Set for periodic evidence, such as an access review; never before collectedAt.
    @Column(name = "valid_until", nullable = true)
    private LocalDate validUntil;

    // Optimistic locking counter, bumped by every write of the evidence and of its control links, so a client that
    // edits an older version is refused instead of overwriting a newer change.
    @Version
    @Column(name = "version", nullable = false)
    private long version;
    // Pull request share of the same organization, only for PULL_REQUEST, as a plain id. The column keeps its name
    // pull_request_id; its composite foreign key with the organization refuses a share of another organization.
    @Column(name = "pull_request_id", nullable = true)
    private UUID pullRequestShareId;

    // Ticket, only for TICKET, as a plain id; the foreign key refuses an id that names no ticket.
    @Column(name = "ticket_id", nullable = true)
    private UUID ticketId;

    // Backup run of the same organization, only for BACKUP_RUN, as a plain id; its composite foreign key with the
    // organization refuses a run of another organization.
    @Column(name = "backup_run_id", nullable = true)
    private UUID backupRunId;

    // Device posture snapshot of the same organization, only for DEVICE_POSTURE, as a plain id; its composite foreign
    // key with the organization refuses a snapshot of another organization.
    @Column(name = "device_posture_snapshot_id", nullable = true, updatable = false)
    private UUID devicePostureSnapshotId;

    // Member who collected the evidence, as a plain user id; null once that user is deleted, which the foreign
    // key's ON DELETE SET NULL does. The detail shows this member's name.
    @Column(name = "collected_by_id", nullable = true)
    private UUID collectedById;

    // Member who created the evidence, as a plain user id; null once that user is deleted.
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;

    // Member who last saved the evidence, as a plain user id; null once that user is deleted. The detail shows this
    // member's name.
    @Column(name = "updated_by_id", nullable = true)
    private UUID updatedById;

    // -------------Enums-----------//

    // Names the one source column that is set; FILE has none.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "type", nullable = false)
    private ComplianceEvidenceType type;

    // -------------Relations-----------//

    // Controls of the organization the evidence proves; no cascade, links stay on delete.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_evidence_controls", schema = "kazan",
            joinColumns = @JoinColumn(name = "evidence_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "control_id", nullable = false))
    private Set<ComplianceControl> controls = new HashSet<>();
}
