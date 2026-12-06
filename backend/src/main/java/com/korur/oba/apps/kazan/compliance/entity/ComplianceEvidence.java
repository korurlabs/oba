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
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Entity representing one piece of evidence of an organization, known by a key such
 * as KEVD-07: proof that its controls work.
 *
 * The type names the one source of the evidence: the matching source column is set
 * and the others are null, which the database checks. A FILE item has no source
 * column; its files are shrine attachments with entity type EVIDENCE. Number and key
 * come from the organization's evidence counter and prefix in
 * {@link ComplianceSetting}, as for controls. The evidence owns its links to controls.
 * Deleting evidence removes the row and its control links; the service deletes its
 * attachments.
 */
@Entity
@Table(name = "compliance_evidence", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceEvidence extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the evidence, set once on create from the request's
     * checked organization and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Sequential number within the organization, from its evidence counter; never reused.
     */
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    /**
     * Key as prefix, hyphen and number with at least two digits (KEVD-07), fixed at creation.
     */
    @Column(name = "key", length = ComplianceEvidenceConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    @Column(name = "title", length = ComplianceEvidenceConstant.TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // Markdown: what the evidence proves.
    @Column(name = "description", length = ComplianceEvidenceConstant.DESCRIPTION_MAX_LENGTH, nullable = true)
    private String description;

    @Column(name = "collected_at", nullable = false)
    private LocalDate collectedAt;

    // Set for periodic evidence, such as an access review; never before collectedAt.
    @Column(name = "valid_until", nullable = true)
    private LocalDate validUntil;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "type", nullable = false)
    private ComplianceEvidenceType type;

    // -------------Relations-----------//

    /**
     * Member who created the evidence; null once that user is deleted.
     *
     * No cascade -- user lifecycle is independent of the evidence.
     *
     * Fetch: EAGER, as for the other user references in kazan.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "created_by_id", nullable = true, updatable = false)
    private User createdBy;

    /**
     * Member who last saved the evidence; null once that user is deleted.
     *
     * No cascade -- user lifecycle is independent of the evidence.
     *
     * Fetch: EAGER, as for the other user references in kazan.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "updated_by_id", nullable = true)
    private User updatedBy;

    /**
     * Member who collected the evidence; null once that user is deleted.
     *
     * No cascade -- user lifecycle is independent of the evidence.
     *
     * Fetch: EAGER, as for the other user references in kazan.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "collected_by_id", nullable = true)
    private User collectedBy;

    /**
     * Pull request share of the same organization; set only for PULL_REQUEST.
     *
     * No cascade -- the source's lifecycle is its own domain's.
     *
     * Fetch: EAGER -- required by Hibernate 6 when the target entity uses @SoftDelete.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "pull_request_id", nullable = true)
    private PullRequestShare pullRequest;

    /**
     * Ticket; set only for TICKET.
     *
     * No cascade -- the source's lifecycle is its own domain's.
     *
     * Fetch: EAGER -- required by Hibernate 6 when the target entity uses @SoftDelete.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "ticket_id", nullable = true)
    private Ticket ticket;

    /**
     * Backup run of the same organization; set only for BACKUP_RUN.
     *
     * No cascade -- the source's lifecycle is its own domain's.
     *
     * Fetch: EAGER, as for the other references of the evidence.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "backup_run_id", nullable = true)
    private BackupRun backupRun;

    /**
     * Controls of the organization the evidence proves.
     *
     * Unidirectional: the other side reads its owners through repository queries.
     * No cascade, since a control is written through its own service; deleting the owner deletes its join rows.
     */
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_evidence_controls", schema = "kazan",
            joinColumns = @JoinColumn(name = "evidence_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "control_id", nullable = false))
    private Set<ComplianceControl> controls = new HashSet<>();
}
