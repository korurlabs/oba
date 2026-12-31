package com.korur.oba.apps.kaya.dutyaction.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;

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
 * @updated 2026-12-31
 */
@Repository
public interface DutyActionProposalRepository
        extends JpaRepository<DutyActionProposal, UUID>, JpaSpecificationExecutor<DutyActionProposal> {

    /**
     * Purpose:
     * Tells whether a duty already has a proposal of the same action, whatever reason was given for it.
     *
     * Bigger picture:
     * An action may be proposed only once for a duty. The answer is a safe basis for that only while the caller holds
     * the lock on the duty: without it, two runs of the check at the same moment can both find nothing and both go on
     * to store the action. So lock the duty first, then look and store in the same transaction.
     *
     * The organization is not part of the search. The caller therefore takes the duty from the run it has locked, and
     * never from a value it was sent, so that it cannot ask about a duty of another organization.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param dutyId      the duty of the locked run
     * @param fingerprint the SHA-256 of the kind and the values of the action, in lower-case hexadecimal
     * @return true when the duty already has a proposal with this fingerprint
     */
    boolean existsByDutyIdAndFingerprint(UUID dutyId, String fingerprint);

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
}
