package com.korur.oba.apps.kazan.playbook.entity;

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
import org.hibernate.annotations.BatchSize;

// 3. Java SDK
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One playbook of an organization, known by a key such as KPBK-03: the response to one scenario, such as ransomware
 * or a lost database, as a set of runbooks the agent may choose from.
 *
 * Bigger picture:
 * Sits above the runbooks: a runbook is a linear checklist for one technical task, a playbook bounds which of those
 * tasks a situation may need. The agent that works an incident or a response exercise reads the alert, the
 * description (which carries any guidance, such as "contain first") and each runbook's description, then picks the
 * runbooks that apply and the order to run them in; the person who approves its plan sees that choice. The playbook
 * stores no order and no condition. A runbook may serve many playbooks and knows none of them; the set is the plain
 * join table {@code kazan.playbook_runbooks}.
 *
 * Number and key come from the organization's playbook key sequence and prefix ({@code KeySequenceKind.PLAYBOOK}),
 * and stay unique within the organization with deleted rows included, so neither is ever handed out twice. A
 * playbook is soft deleted, as a runbook is.
 *
 * The version is Hibernate's optimistic lock. Every update names the version it read, and the write is refused with
 * 409 when the stored version differs, so two admins who edit the same playbook cannot overwrite each other unseen.
 *
 * A playbook answers incidents (ISO/IEC 27001:2022 A.5.24 to A.5.26), so it links to the controls it implements.
 * It has no asset link of its own: its assets are the assets of its runbooks, read when it is shown, so the two can
 * never disagree.
 *
 * The members who created and last saved the playbook are plain user ids, not relations; the foreign keys clear an
 * id when its user is deleted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
@Entity
@Table(name = "playbooks", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class Playbook extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    // Organization that owns the playbook, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Number within the organization from its playbook counter; never reused, deleted rows included.
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    // Prefix, hyphen and number with at least two digits (KPBK-03), fixed at creation.
    @Column(name = "key", length = PlaybookConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    // Short name of the playbook; the database refuses a blank one.
    @Column(name = "title", length = PlaybookConstant.TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // Markdown: the scenario the playbook answers and any guidance the agent follows when it picks runbooks.
    @Column(name = "description", length = PlaybookConstant.DESCRIPTION_MAX_LENGTH, nullable = true)
    private String description;

    // Member who created the playbook, as a plain user id; null once that user is deleted.
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;

    // Member who last saved the playbook, as a plain user id; null once that user is deleted.
    @Column(name = "updated_by_id", nullable = true)
    private UUID updatedById;

    // Optimistic locking counter, bumped by every write, so a client that edits an older version is refused instead
    // of overwriting a newer change.
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // -------------Relations-----------//

    // The runbooks the agent may choose from, 1 to 20 and each once, checked on the request. A set: the agent decides
    // which apply and their order, so the playbook keeps none.
    // No cascade: a runbook lives on its own and is never written through a playbook; only the join rows change.
    // A runbook soft deleted behind the delete check stays in the join table, and Hibernate leaves it out of the set.
    // BatchSize: the list reads the runbook count of every playbook without one query per row.
    @Builder.Default
    @BatchSize(size = 100)
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "playbook_runbooks", schema = "kazan",
            joinColumns = @JoinColumn(name = "playbook_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "runbook_id", nullable = false))
    private Set<Runbook> runbooks = new HashSet<>();

    // The controls this playbook implements, each once; an update replaces the set as a whole.
    // No cascade: a control lives in the compliance domain and is never written through a playbook; only the join
    // rows change. The database deletes the links of a deleted control, and a soft deleted playbook keeps its rows.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "playbook_controls", schema = "kazan",
            joinColumns = @JoinColumn(name = "playbook_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "control_id", nullable = false))
    private Set<ComplianceControl> controls = new HashSet<>();
}
