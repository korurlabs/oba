package com.korur.oba.apps.kaya.dutyaction.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.dto.request.DutyActionProposalRequest;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Stores the marketing actions that an agent on a standing duty proposes, once they keep the fixed rules.
 *
 * Bigger picture:
 * The write side of the duty action domain. A proposal is only put on record, and a stored proposal never changes. Code
 * checks the fixed rules only. Whether a stored action is a good idea is for the reviewer agent to judge, and
 * {@link DutyActionVerdictService} stores its verdict. No proposal is run yet.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public interface DutyActionProposalService {

    /**
     * Purpose:
     * Stores an action that the agent's own running duty run proposes for its duty. The organization and the duty of
     * the proposal come from the run, and the content is stored exactly as given.
     *
     * Bigger picture:
     * The content is checked first, then the run and its duty, then whether the duty may have the action, and last
     * the number of proposals of the run. The first refusal decides the answer and stores nothing. A full run that
     * repeats an action too early therefore learns that first. One run never stores the same action twice, so a
     * caller that got no answer can safely repeat the call.
     *
     * A caller with its own transaction meets three conditions. The transaction is read-write, because the duty and
     * the run are locked. It has not loaded the duty earlier, because a loaded duty is not refreshed and the check
     * would see its old values. It runs at READ COMMITTED, because at a stricter level the lookup and the count can
     * miss a proposal or a verdict that was committed while the call waited for the lock.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2027-01-01
     * @param agent   the calling agent
     * @param runId   the run that proposes the action
     * @param request the proposal as the agent wrote it
     * @return the stored proposal with its generated id and time
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException KAY_DTY_013 when the kind is not on
     *         the list; KAY_DTY_014 when the values are not an object of 1 to 20 allowed texts; KAY_DTY_015 when the
     *         reason is not allowed; KAY_DTY_016 when the expectation is not;
     *         KAY_DTY_019 when the values do not have exactly the names that the kind takes; KAY_DTY_020 when a value
     *         holds a hidden character
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_AGW_012 when the agent's
     *         organization has no such run, or the caller is not an agent
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException KAY_AGW_001 when the run belongs to
     *         another agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_AGW_053 when the run works on a
     *         ticket; KAY_AGW_019 when the run is not RUNNING; KAY_AGW_054 when the duty of the run is stopped, paused,
     *         gone or belongs to another agent; KAY_DTY_017 when the action waits for a verdict, with the end of that
     *         wait as proposableAgainFrom, which holds only if no verdict comes before it; KAY_DTY_027 when the action
     *         is approved; KAY_DTY_028 when it was refused less than 7 days ago, with the end of the 7 days as
     *         proposableAgainFrom; KAY_DTY_029 when this run made the latest proposal of the action; KAY_DTY_018 when
     *         the run already proposed 20 actions
     */
    DutyActionProposal proposeAction(User agent, UUID runId, DutyActionProposalRequest request);
}
