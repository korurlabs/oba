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

// 4. Internal
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * One step of a playbook: what the agent does, the optional shell command it runs and the outcome that counts as
 * success, at its place in the order the agent works the steps.
 *
 * Bigger picture:
 * A row of {@code kazan.playbook_steps}, owned by {@link Playbook#getSteps()}: it exists only inside its playbook
 * and is written only through it. An update of the playbook replaces its steps as a whole, so a step has no history
 * of its own and is removed for good when it leaves the list; a soft deleted playbook keeps its steps. The position
 * is unique within the playbook.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Entity
@Table(name = "playbook_steps", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class PlaybookStep extends BaseEntity {

    // -------------Atts-----------//

    // Zero-based place of the step in the order the agent works the steps; unique within the playbook.
    @Column(name = "position", nullable = false)
    private int position;

    // Short name of the step; the database refuses a blank one.
    @Column(name = "title", length = PlaybookConstant.STEP_TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // What the agent does, Markdown; the database refuses a blank one.
    @Column(name = "instructions", length = PlaybookConstant.STEP_INSTRUCTIONS_MAX_LENGTH, nullable = false)
    private String instructions;

    // The shell command the agent runs, or null for a step without one; never blank.
    @Column(name = "command", length = PlaybookConstant.STEP_COMMAND_MAX_LENGTH, nullable = true)
    private String command;

    // What the agent compares its result with to pass or fail the step; the database refuses a blank one.
    @Column(name = "expected_outcome", length = PlaybookConstant.STEP_EXPECTED_OUTCOME_MAX_LENGTH, nullable = false)
    private String expectedOutcome;

    // -------------Relations-----------//

    // Playbook the step belongs to, set once when the step joins it. No cascade: the playbook owns the step.
    // EAGER, because Hibernate 6 does not support a LAZY to-one association to an entity that uses @SoftDelete.
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "playbook_id", nullable = false, updatable = false)
    private Playbook playbook;
}
