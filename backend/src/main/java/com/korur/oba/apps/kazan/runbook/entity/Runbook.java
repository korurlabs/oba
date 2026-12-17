package com.korur.oba.apps.kazan.runbook.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.BatchSize;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.runbook.constant.RunbookConstant;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One runbook of an organization, known by a key such as KRBK-07: a linear checklist for
 * one technical task, an ordered list of steps an agent performs, each with its
 * instructions, an optional shell command and the outcome that passes it.
 *
 * Bigger picture:
 * A drill ticket names the runbook its agent performs, and a vulnerability may name the
 * runbook that answers it. Number and key come from the organization's runbook
 * key sequence and prefix ({@code KeySequenceKind.RUNBOOK}), as for risks, and stay unique within
 * the organization with deleted rows included, so neither is ever handed out twice.
 * The steps are rows of {@code kazan.runbook_steps} owned by the runbook, read in
 * position order: the agent reads them from the runbook when it works a drill ticket. An
 * update replaces them as a whole, so a runbook has no step history of its own.
 * A runbook is soft deleted, as a compliance risk is, and a delete is refused
 * while a drill ticket that is not DONE or a vulnerability still names it.
 *
 * The version is Hibernate's optimistic lock. Every update names the version it read,
 * and the write is refused with 409 when the stored version differs, so two admins who
 * edit the same runbook cannot overwrite each other unseen.
 *
 * A runbook is how controls are carried out (ISO/IEC 27001:2022 A.8.13 backup, A.5.37 documented operating
 * procedures), so it links to the controls it implements and to the inventory assets it acts on. The join tables
 * carry no organization column, so {@link com.korur.oba.apps.kazan.runbook.validator.RunbookLinkValidator} is the
 * guard against a link to another organization's control or asset.
 *
 * The members who created and last saved the runbook are plain user ids, not
 * relations, as on a compliance risk; the foreign keys clear an id when its user is
 * deleted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
@Entity
@Table(name = "runbooks", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class Runbook extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    // Organization that owns the runbook, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Number within the organization from its runbook counter; never reused, deleted rows included.
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    // Prefix, hyphen and number with at least two digits (KRBK-07), fixed at creation.
    @Column(name = "key", length = RunbookConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    // Short name of the runbook; the database refuses a blank one.
    @Column(name = "title", length = RunbookConstant.TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // Markdown: purpose, scope and preconditions of the runbook.
    @Column(name = "description", length = RunbookConstant.DESCRIPTION_MAX_LENGTH, nullable = true)
    private String description;

    // Member who created the runbook, as a plain user id; null once that user is deleted.
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;

    // Member who last saved the runbook, as a plain user id; null once that user is deleted.
    @Column(name = "updated_by_id", nullable = true)
    private UUID updatedById;

    // Optimistic locking counter, bumped by every write, so a client that edits an older version is refused instead
    // of overwriting a newer change.
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // -------------Relations-----------//

    // The steps in the order the agent works them; 1 to 50, checked on the request.
    // Cascade ALL + orphanRemoval: a step exists only inside its runbook, and a step that leaves the list is
    // deleted. The soft delete of a runbook writes only its own row, so its steps stay with it.
    // BatchSize: the list reads the step count of every runbook without one query per row.
    @Builder.Default
    @BatchSize(size = 100)
    @OneToMany(mappedBy = "runbook", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<RunbookStep> steps = new ArrayList<>();

    // The controls this runbook implements, each once; an update replaces the set as a whole.
    // No cascade: a control lives in the compliance domain and is never written through a runbook; only the join
    // rows change. The database deletes the links of a deleted control, and a soft deleted runbook keeps its rows.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "runbook_controls", schema = "kazan",
            joinColumns = @JoinColumn(name = "runbook_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "control_id", nullable = false))
    private Set<ComplianceControl> controls = new HashSet<>();

    // The inventory assets this runbook acts on, each once; an update replaces the set as a whole.
    // No cascade, for the same reason as the controls. A playbook reads its assets from these rows of its runbooks.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "runbook_assets", schema = "kazan",
            joinColumns = @JoinColumn(name = "runbook_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "asset_id", nullable = false))
    private Set<ComplianceAsset> assets = new HashSet<>();
}
