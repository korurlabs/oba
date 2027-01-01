package com.korur.oba.apps.kaya.dutyaction.repository;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.dto.projection.UnapprovedDutyActionProjection;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;

/**
 * Purpose:
 * Stores and reads the marketing actions that agents on standing duties propose.
 *
 * Bigger picture:
 * A proposal stays exactly as the agent made it, so nothing may call the update and delete methods this interface
 * inherits.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@Repository
public interface DutyActionProposalRepository
        extends JpaRepository<DutyActionProposal, UUID>, JpaSpecificationExecutor<DutyActionProposal> {

    /**
     * Purpose:
     * Finds the latest attempt at the same action for a duty, whatever reason was given for it.
     *
     * Bigger picture:
     * Only the latest attempt decides whether the action may be proposed again, and the next one is numbered after it.
     * The answer is a safe basis for that only while the caller holds the lock on the duty: without it, two calls at
     * the same moment can both find the same attempt and both go on to store the next one. So lock the duty first, then
     * look and store in the same transaction.
     *
     * The organization is not part of the search. The caller therefore takes the duty from the run it has locked, and
     * never from a value it was sent, so that it cannot ask about a duty of another organization.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2027-01-01
     * @param dutyId      the duty of the locked run
     * @param fingerprint the SHA-256 of the kind and the values of the action, in lower-case hexadecimal
     * @return the proposal with the highest attempt, empty when the duty has none with this fingerprint
     */
    Optional<DutyActionProposal> findFirstByDutyIdAndFingerprintOrderByAttemptDesc(UUID dutyId, String fingerprint);

    /**
     * Purpose:
     * Counts the actions one run proposed for its duty.
     *
     * Bigger picture:
     * A run may propose only a limited number of actions. The count is a safe basis for that maximum only while the
     * caller holds the lock on the duty: without it, two proposals at the same moment can both count the same free
     * place and both take it. So lock the duty first and count after it, in the same transaction.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param runId the run whose proposals are counted
     * @return the number of proposals of the run, 0 when it has none
     */
    long countByRunId(UUID runId);

    /**
     * Purpose:
     * Finds a proposed action of one organization.
     *
     * Bigger picture:
     * The id of a proposal can come from a caller. A proposal of another organization is therefore answered in the same
     * way as an unknown id, so that the caller can neither act on it nor learn that it exists.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param id             the proposed action
     * @param organizationId the organization the proposed action must belong to
     * @return the proposed action, empty when the organization has none with this id
     */
    Optional<DutyActionProposal> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds the newest proposed actions of a duty that were refused or that expired without a verdict.
     *
     * Bigger picture:
     * Approved and waiting actions are left out before the limit applies, so they take no place. A verdict is joined
     * by the proposal alone: if it had to name the same organization too, an approval that names another one would read
     * as no verdict, and its action as expired. A refusal is compared with the organization instead, so its reason
     * never reaches another organization.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @param organizationId the organization the proposed actions must belong to
     * @param dutyId         the duty the actions were proposed for
     * @param refused        the decision {@link DutyActionDecision#REFUSED}
     * @param expiredUntil   the latest creation time, itself included, at which a proposal without a verdict is expired
     * @param limit          the most actions to return
     * @return the actions, newest proposal first, empty when there are none
     */
    @Query("""
            SELECT p.id AS proposalId, p.createdAt AS proposedAt, p.kind AS kind, p.actionValues AS actionValues,
                p.reason AS reason, v.reason AS refusalReason, v.createdAt AS decidedAt
            FROM DutyActionProposal p
            LEFT JOIN DutyActionVerdict v ON v.proposalId = p.id
            WHERE p.organizationId = :organizationId AND p.dutyId = :dutyId
              AND ((v.decision = :refused AND v.organizationId = p.organizationId)
                OR (v.id IS NULL AND p.createdAt <= :expiredUntil))
            ORDER BY p.createdAt DESC, p.id DESC
            """)
    List<UnapprovedDutyActionProjection> findLatestUnapprovedActions(@Param("organizationId") UUID organizationId,
            @Param("dutyId") UUID dutyId, @Param("refused") DutyActionDecision refused,
            @Param("expiredUntil") Instant expiredUntil, Limit limit);
}
