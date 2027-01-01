package com.korur.oba.apps.kaya.dutyaction.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.dto.response.DutyActionReviewResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads the marketing actions that agents on a standing duty propose, for the reviewer agent that judges them.
 *
 * Bigger picture:
 * The read side of the duty action domain. {@link DutyActionProposalService} stores the proposals and
 * {@link DutyActionVerdictService} stores the verdicts.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public interface DutyActionProposalQueryService {

    /**
     * Purpose:
     * Gives the configured reviewer agent a proposed action of its own organization, with the duty it is meant for
     * and the verdict on it, if there is one.
     *
     * Bigger picture:
     * Any other caller is refused before anything is read. Reading decides nothing, so a proposal that is expired or
     * already judged, one of a paused or stopped duty and one of the reviewer itself can all be read.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2027-01-01
     * @param reviewer   the caller, who must be the reviewer agent
     * @param proposalId the proposed action to read
     * @return the proposed action as the reviewer agent reads it
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException KAY_AGW_045 when the caller is not the
     *         reviewer agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_DTY_026 when the organization of the
     *         reviewer has no such proposal, including one of another organization; KAY_DTY_001 when the organization
     *         no longer has the duty of the proposal
     */
    DutyActionReviewResponse getProposalForReview(User reviewer, UUID proposalId);
}
