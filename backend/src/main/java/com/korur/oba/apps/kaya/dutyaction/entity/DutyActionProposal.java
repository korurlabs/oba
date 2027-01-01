package com.korur.oba.apps.kaya.dutyaction.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.constant.DutyActionProposalConstant;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Holds one marketing action that a run of a duty proposed, a row of kaya.duty_action_proposals: the kind of action,
 * its values, why it is proposed and what is expected of it. The creation time is the time of the proposal.
 *
 * Bigger picture:
 * An action must be judged and run exactly as the agent proposed it, so a proposal is only ever inserted. Hibernate
 * treats the entity as immutable, every column is excluded from updates and there is no setter for a field of the
 * proposal, so a stray change can never rewrite what was proposed. The organization, the duty and the run are plain
 * ids, so a proposal loads no row of another domain.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@Entity
@Immutable
@Table(name = "duty_action_proposals", schema = "kaya")
@AttributeOverride(name = "updatedAt",
        column = @Column(name = "updated_at", columnDefinition = "TIMESTAMP WITH TIME ZONE",
                nullable = false, updatable = false))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class DutyActionProposal extends BaseEntity {

    // -------------Atts-----------//

    // Organization that owns the duty.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Duty that the action is proposed for.
    @Column(name = "duty_id", nullable = false, updatable = false)
    private UUID dutyId;

    // Run that proposed the action.
    @Column(name = "run_id", nullable = false, updatable = false)
    private UUID runId;

    // What the action applies to and with which settings, as a text for each name.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "action_values", columnDefinition = "jsonb", nullable = false, updatable = false)
    private Map<String, String> actionValues;

    // Why the agent proposes the action.
    @Column(name = "reason", length = DutyJournalConstant.TEXT_MAX_LENGTH, nullable = false, updatable = false)
    private String reason;

    // What the agent expects the action to bring about.
    @Column(name = "expectation", length = DutyJournalConstant.TEXT_MAX_LENGTH, nullable = false, updatable = false)
    private String expectation;

    // SHA-256 of the kind and the values, in hexadecimal. The reason is not part of it, so the same action proposed
    // again for another reason is still recognised as a repeat.
    @Column(name = "fingerprint", length = 64, nullable = false, updatable = false)
    private String fingerprint;

    // Which proposal of this action for the duty this is: 1 for the first, one more for each time the action is
    // proposed again. The database accepts each number once for the same duty and fingerprint.
    @Column(name = "attempt", nullable = false, updatable = false)
    private int attempt;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false, updatable = false)
    private DutyActionKind kind;

    /**
     * Purpose:
     * Gives the values of the action to read. An attempt to change the returned map throws.
     *
     * Bigger picture:
     * What was proposed never changes, so a caller gets a copy instead of the map of the proposal. A row written with
     * plain SQL can hold a name without a value, and the copy keeps it, which {@link Map#copyOf(Map)} would refuse.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @return the values by name, unmodifiable, or null when the proposal has none
     */
    public Map<String, String> getActionValues() {
        // A proposal that is still being built can lack its values, and there is nothing to copy then.
        if (actionValues == null) {
            return null;
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(actionValues));
    }

    /**
     * Purpose:
     * Gives the end of the time for a verdict on this stored proposal: its creation time plus
     * {@link DutyActionProposalConstant#VERDICT_WINDOW}.
     *
     * Bigger picture:
     * The end that a reader is shown and the end that refuses a verdict must be the same moment, so it is computed
     * only here. It is not stored, because the creation time already fixes it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @return the first moment at which no verdict can be given any more
     */
    public Instant getVerdictWindowEnd() {
        return getCreatedAt().plus(DutyActionProposalConstant.VERDICT_WINDOW);
    }

    /**
     * Purpose:
     * Tells whether the time for a verdict on this stored proposal is over. The exact end of
     * {@link DutyActionProposalConstant#VERDICT_WINDOW} counts as over.
     *
     * Bigger picture:
     * A proposal without a verdict expires as refused once this is true. That is computed and never stored, because
     * the row must not change. The method does not know whether a verdict exists, so the caller checks that.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param now the current time, from the application clock that also sets the creation time
     * @return true when no verdict can be given any more
     */
    public boolean isVerdictWindowOver(Instant now) {
        return !now.isBefore(getVerdictWindowEnd());
    }
}
