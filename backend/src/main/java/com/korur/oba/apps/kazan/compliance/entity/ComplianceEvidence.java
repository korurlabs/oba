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
import jakarta.persistence.ManyToOne;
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
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;
import com.korur.oba.shrine.identity.entity.User;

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
 * {@link ComplianceSetting}, as for controls, and stay unique within the
 * organization with deleted rows included, so neither is ever handed out twice. The
 * evidence owns its links to controls. Evidence is soft deleted, as a
 * {@link com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability} is: the row and
 * its control links stay and every read leaves it out. It is deleted through
 * {@link com.korur.oba.dojo.repository.SoftDeleteRepository#deleteByIdWithoutRelations},
 * since a JPA delete would also remove its join rows.
 *
 * The version is Hibernate's optimistic lock. Every client write names the version
 * it read, from {@link #getVersion()}, and the write is refused with 409 when the
 * stored version differs, so two admins who edit the same evidence item or its
 * control links cannot overwrite each other unseen.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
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

    // -------------Enums-----------//

    // Names the one source column that is set; FILE has none.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "type", nullable = false)
    private ComplianceEvidenceType type;

    // -------------Relations-----------//

    // The member who created the evidence; null once that user is deleted.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "created_by_id", nullable = true, updatable = false)
    private User createdBy;

    // The member who saved the evidence last; null once that user is deleted.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "updated_by_id", nullable = true)
    private User updatedBy;

    // The member who collected the evidence; null once that user is deleted.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "collected_by_id", nullable = true)
    private User collectedBy;

    // Pull request share of the same organization, only for PULL_REQUEST; EAGER for its @SoftDelete.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "pull_request_id", nullable = true)
    private PullRequestShare pullRequest;

    // Ticket, only for TICKET; EAGER for its @SoftDelete.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "ticket_id", nullable = true)
    private Ticket ticket;

    // Backup run of the same organization, only for BACKUP_RUN; EAGER for its @SoftDelete, which Hibernate 6
    // requires when both sides use it.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "backup_run_id", nullable = true)
    private BackupRun backupRun;

    // Controls of the organization the evidence proves; no cascade, links stay on delete.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_evidence_controls", schema = "kazan",
            joinColumns = @JoinColumn(name = "evidence_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "control_id", nullable = false))
    private Set<ComplianceControl> controls = new HashSet<>();
}
