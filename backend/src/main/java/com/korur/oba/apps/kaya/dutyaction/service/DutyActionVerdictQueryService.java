package com.korur.oba.apps.kaya.dutyaction.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;

/**
 * Purpose:
 * Reads the verdicts of the reviewer agent on proposed marketing actions.
 *
 * Bigger picture:
 * The read side of the verdicts in the duty action domain. {@link DutyActionVerdictService} stores them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
public interface DutyActionVerdictQueryService {

    /**
     * Purpose:
     * Finds the verdict on a proposed action of the organization.
     *
     * Bigger picture:
     * No access is checked here: the caller makes sure that its user may read the proposal and passes the organization
     * that the proposal belongs to. A proposal without a verdict is normal, so it is an empty answer and not an
     * exception.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @param organizationId the organization of the proposed action
     * @param proposalId     the proposed action
     * @return the verdict, empty when the organization has none on this proposal, including a verdict of another
     *         organization
     */
    Optional<DutyActionVerdict> findVerdict(UUID organizationId, UUID proposalId);
}
