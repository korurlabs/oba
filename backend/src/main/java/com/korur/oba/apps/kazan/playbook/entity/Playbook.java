package com.korur.oba.apps.kazan.playbook.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One playbook of an organization, known by a key such as KPBK-03: the response to one scenario, such as ransomware
 * or a lost database, as an ordered list of runbooks, each with a plain-text condition that says when to run it.
 *
 * Bigger picture:
 * Sits above the runbooks: a runbook is a linear checklist for one technical task, a playbook decides which of those
 * tasks a situation needs. The agent that works an incident or a response exercise reads the alert, weighs every
 * entry's condition and records in the ticket's comments which runbooks it ran and why. A runbook may serve many
 * playbooks and knows none of them; the entries are rows of {@code kazan.playbook_runbooks} owned by the playbook,
 * read in position order, and an update replaces them as a whole.
 *
 * Number and key come from the organization's playbook key sequence and prefix ({@code KeySequenceKind.PLAYBOOK}),
 * and stay unique within the organization with deleted rows included, so neither is ever handed out twice. A
 * playbook is soft deleted, as a runbook is.
 *
 * The version is Hibernate's optimistic lock. Every update names the version it read, and the write is refused with
 * 409 when the stored version differs, so two admins who edit the same playbook cannot overwrite each other unseen.
 *
 * The members who created and last saved the playbook are plain user ids, not relations; the foreign keys clear an
 * id when its user is deleted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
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

    // Markdown: the scenario the playbook answers.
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

    // The runbook entries in the order the agent weighs them; 1 to 20, checked on the request.
    // Cascade ALL + orphanRemoval: an entry exists only inside its playbook, and an entry that leaves the list is
    // deleted. The soft delete of a playbook writes only its own row, so its entries stay with it.
    // BatchSize: the list reads the entry count of every playbook without one query per row.
    @Builder.Default
    @BatchSize(size = 100)
    @OneToMany(mappedBy = "playbook", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<PlaybookRunbook> runbooks = new ArrayList<>();
}
