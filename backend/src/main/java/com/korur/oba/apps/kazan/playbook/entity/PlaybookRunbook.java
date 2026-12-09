package com.korur.oba.apps.kazan.playbook.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * One entry of a playbook: the runbook it may run and the plain-text condition that says when, at its place in the
 * order the agent weighs the entries.
 *
 * Bigger picture:
 * A row of {@code kazan.playbook_runbooks}, owned by {@link Playbook#getRunbooks()}: it exists only inside its
 * playbook and is written only through it. An update of the playbook replaces its entries as a whole, so an entry has
 * no history of its own. The runbook is a plain id, since the playbook domain reads runbooks only through the runbook
 * query service; the database refuses a runbook that does not exist, and the runbook domain refuses to delete one a
 * live playbook names. Position and runbook are each unique within the playbook.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Entity
@Table(name = "playbook_runbooks", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class PlaybookRunbook extends BaseEntity {

    // -------------Atts-----------//

    // The runbook this entry may run, as a plain id of a live runbook of the playbook's organization.
    @Column(name = "runbook_id", nullable = false)
    private UUID runbookId;

    // Zero-based place of the entry in the order the agent weighs the entries; unique within the playbook.
    @Column(name = "position", nullable = false)
    private int position;

    // When the runbook is run, such as "if the database is unreachable"; the database refuses a blank one.
    @Column(name = "condition", length = PlaybookConstant.CONDITION_MAX_LENGTH, nullable = false)
    private String condition;

    // -------------Relations-----------//

    // Playbook the entry belongs to, set once when the entry joins it. No cascade: the playbook owns the entry.
    // EAGER, because Hibernate 6 does not support a LAZY to-one association to an entity that uses @SoftDelete.
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "playbook_id", nullable = false, updatable = false)
    private Playbook playbook;
}
