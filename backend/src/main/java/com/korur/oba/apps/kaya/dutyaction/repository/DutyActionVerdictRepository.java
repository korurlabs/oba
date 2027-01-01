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
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;

/**
 * Purpose:
 * Stores and reads the verdicts of reviewer agents on proposed marketing actions.
 *
 * Bigger picture:
 * A verdict is final, so nothing may call the update and delete methods this interface inherits.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@Repository
public interface DutyActionVerdictRepository
        extends JpaRepository<DutyActionVerdict, UUID>, JpaSpecificationExecutor<DutyActionVerdict> {

    /**
     * Purpose:
     * Tells whether a proposed action already has a verdict, whatever it decided.
     *
     * Bigger picture:
     * The answer is a safe basis for a new verdict only while the caller holds the lock on the duty of the proposal:
     * without it, two reviews at the same moment can both find nothing and both go on to store a verdict.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param proposalId the proposal to look for
     * @return true when the proposal has a verdict
     */
    boolean existsByProposalId(UUID proposalId);

    /**
     * Purpose:
     * Finds the verdict on a proposed action of one organization.
     *
     * Bigger picture:
     * A proposal has at most one verdict. A verdict of another organization is answered in the same way as no verdict,
     * so that a caller never learns what another organization decided.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @param proposalId     the proposed action that is judged
     * @param organizationId the organization the verdict must belong to
     * @return the verdict, empty when the organization has none on this proposal
     */
    Optional<DutyActionVerdict> findByProposalIdAndOrganizationId(UUID proposalId, UUID organizationId);
}
