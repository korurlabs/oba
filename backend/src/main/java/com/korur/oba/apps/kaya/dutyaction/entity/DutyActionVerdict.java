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
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.constant.DutyActionProposalConstant;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Holds the verdict of a reviewer agent on one proposed marketing action, a row of kaya.duty_action_verdicts: the
 * decision, why it was given and who gave it. The creation time is the time of the verdict.
 *
 * Bigger picture:
 * An action is judged once and for good, so a verdict is only ever inserted. Hibernate treats the entity as immutable,
 * every column is excluded from updates and there is no setter for a field of the verdict, so a stray change can never
 * turn a refusal into an approval. The proposal, the organization and the reviewer are plain ids, so a verdict loads
 * no other row.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@Entity
@Immutable
@Table(name = "duty_action_verdicts", schema = "kaya")
@AttributeOverride(name = "updatedAt",
        column = @Column(name = "updated_at", columnDefinition = "TIMESTAMP WITH TIME ZONE",
                nullable = false, updatable = false))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class DutyActionVerdict extends BaseEntity {

    // -------------Atts-----------//

    // Proposal that is judged. The database accepts one verdict for each proposal.
    @Column(name = "proposal_id", nullable = false, updatable = false, unique = true)
    private UUID proposalId;

    // Organization that owns the proposal.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // User of the agent that gave the verdict.
    @Column(name = "reviewer_agent_user_id", nullable = false, updatable = false)
    private UUID reviewerAgentUserId;

    // Why the reviewer decided so, for an approval too.
    @Column(name = "reason", length = DutyJournalConstant.TEXT_MAX_LENGTH, nullable = false, updatable = false)
    private String reason;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "decision", nullable = false, updatable = false)
    private DutyActionDecision decision;

    /**
     * Purpose:
     * Gives the end of the wait after this stored refusal: its creation time plus
     * {@link DutyActionProposalConstant#REFUSED_ACTION_WAIT}.
     *
     * Bigger picture:
     * The moment that an agent is told and the moment that lets the action through must be the same, so it is computed
     * only here. It means nothing for an approval, because an approved action is never proposed again. The method does
     * not look at the decision, so the caller checks that first.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @return the first moment at which a later run may propose the refused action again
     */
    public Instant getProposableAgainFrom() {
        return getCreatedAt().plus(DutyActionProposalConstant.REFUSED_ACTION_WAIT);
    }
}
