package com.korur.oba.apps.skills.dutyjournal.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.Immutable;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Holds one entry of a duty's journal, a row of skills.duty_journal_entries: what a run of the duty saw, what it did and
 * why. The creation time is the time of the entry.
 *
 * Bigger picture:
 * The person behind a duty must be able to trust its journal, so an entry is only ever inserted. Hibernate treats the
 * entity as immutable, every column is excluded from updates and there is no setter for a field of the entry, so a
 * stray change can never rewrite the journal. The organization, the duty and the run are plain ids, so an entry loads
 * no row of another domain.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
@Entity
@Immutable
@Table(name = "duty_journal_entries", schema = "skills")
@AttributeOverride(name = "updatedAt",
        column = @Column(name = "updated_at", columnDefinition = "TIMESTAMP WITH TIME ZONE",
                nullable = false, updatable = false))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class DutyJournalEntry extends BaseEntity {

    // -------------Atts-----------//

    // Organization that owns the duty.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Duty whose journal holds the entry.
    @Column(name = "duty_id", nullable = false, updatable = false)
    private UUID dutyId;

    // Run that wrote the entry.
    @Column(name = "run_id", nullable = false, updatable = false)
    private UUID runId;

    // What the run saw.
    @Column(name = "observation", length = DutyJournalConstant.TEXT_MAX_LENGTH, nullable = false, updatable = false)
    private String observation;

    // What the run did.
    @Column(name = "action", length = DutyJournalConstant.TEXT_MAX_LENGTH, nullable = false, updatable = false)
    private String action;

    // Why the run did it.
    @Column(name = "reason", length = DutyJournalConstant.TEXT_MAX_LENGTH, nullable = false, updatable = false)
    private String reason;
}
