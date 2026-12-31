package com.korur.oba.apps.kaya.dutyaction.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Stores the verdict of the reviewer agent on a proposed marketing action: approved or refused, with a reason.
 *
 * Bigger picture:
 * The write side of the verdicts in the duty action domain. A proposed action gets one verdict, and a stored verdict
 * never changes. An approval is only put on record: storing it does not run the action.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public interface DutyActionVerdictService {

    /**
     * Purpose:
     * Stores the verdict of the configured reviewer agent on a proposed action of its own organization. The
     * organization of the verdict comes from the proposal, and the reason is stored exactly as given.
     *
     * Bigger picture:
     * The caller is checked first, then what it sent, then the proposal and its run, and last, under the lock of the
     * duty, the duty, an earlier verdict and the time. The first refusal decides the answer and stores nothing. A
     * repeated verdict therefore learns that the action is already judged, even when its time is over too. A stop of
     * the duty that is saved while the verdict waits for the lock wins.
     *
     * A caller with its own transaction meets three conditions. The transaction is read-write, because the duty is
     * locked. It has not loaded the duty earlier, because a loaded duty is not refreshed and the check would see its
     * old values. It runs at READ COMMITTED, because at a stricter level the lookup can miss a verdict that was
     * committed while the call waited for the lock.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param reviewer   the calling agent
     * @param proposalId the proposed action to judge
     * @param decision   whether the action is approved or refused
     * @param reason     why, as the reviewer wrote it; an approval needs one too
     * @return the stored verdict with its generated id and time
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException KAY_AGW_045 when the caller is not the
     *         configured reviewer agent; KAY_DTY_022 when it is the agent of the run that proposed the action or the
     *         current agent of the duty
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException GEN_VAL_002 when the decision is
     *         missing; KAY_DTY_021 when the reason is not allowed
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_DTY_026 when the reviewer's
     *         organization has no such proposal; KAY_AGW_012 when the run of the proposal is gone
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_DTY_023 when the duty is stopped,
     *         paused or gone; KAY_DTY_024 when the action already has a verdict; KAY_DTY_025 when the time for a
     *         verdict is over
     */
    DutyActionVerdict giveVerdict(User reviewer, UUID proposalId, DutyActionDecision decision, String reason);
}
