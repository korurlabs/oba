package com.korur.oba.apps.kaya.dutyaction.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.duty.constant.DutyConstant;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.dutyaction.constant.DutyActionVerdictExceptionLogConstant;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Holds the checks of a verdict on a proposed action: it has a decision, its reason can be stored as written, the
 * action exists, its reviewer did not propose the action, and the action can still be judged.
 *
 * Bigger picture:
 * A verdict can not be changed afterwards, so a wrong one is refused before anything is stored. The reason is
 * untrusted text of an agent and reaches no log line and no refusal. An accepted reason can hold characters that its
 * reader does not see, so whoever shows it must mark them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@Component
@RequiredArgsConstructor
public class DutyActionVerdictValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyActionVerdictValidator.class);
    private static final Pattern CONTENT = Pattern.compile(DutyConstant.CONTENT_PATTERN);
    private static final Pattern STORABLE_TEXT = Pattern.compile(DutyJournalConstant.STORABLE_TEXT_PATTERN);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Refuses a verdict without a decision.
     *
     * Bigger picture:
     * The column of the decision is required too, but it may not be the one to refuse: the database writes the whole
     * row of a failed insert to its log, and that row holds the untrusted reason.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param proposalId the proposed action that is judged
     * @param decision   what the reviewer decided, null when it gave no decision
     * @throws ValidationException if the decision is missing
     */
    public void ensureDecisionGiven(UUID proposalId, DutyActionDecision decision) {
        // The reviewer did not say whether the action may run.
        if (decision == null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionVerdictExceptionLogConstant.VERDICT_NOT_ALLOWED, proposalId,
                    ExceptionValidationError.FIELD_IS_NULL.getCode());
            throw new ValidationException(ExceptionValidationError.FIELD_IS_NULL);
        }
    }

    /**
     * Purpose:
     * Refuses a reason that is missing, too long, only spaces or not storable as written.
     *
     * Bigger picture:
     * An approval needs a reason as much as a refusal does. A reason that passes is not trimmed or changed.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param proposalId the proposed action that is judged
     * @param reason     the reason as the reviewer wrote it
     * @throws ValidationException if the reason is not allowed
     */
    public void ensureReasonStorable(UUID proposalId, String reason) {
        // The length is counted in characters, as the column counts them, and comes first, so no pattern reads a huge
        // text.
        if (reason == null
                || reason.codePointCount(0, reason.length()) > DutyJournalConstant.TEXT_MAX_LENGTH
                || !CONTENT.matcher(reason).matches()
                || !STORABLE_TEXT.matcher(reason).matches()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionVerdictExceptionLogConstant.VERDICT_NOT_ALLOWED, proposalId,
                    ExceptionDomainKayaError.VAL_DUTY_ACTION_VERDICT_REASON_INVALID.getCode());
            throw new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VERDICT_REASON_INVALID);
        }
    }

    /**
     * Purpose:
     * Refuses to read or judge a proposed action that was not found, and returns the action otherwise.
     *
     * Bigger picture:
     * The caller looks the action up within the organization of the reviewer. An unknown id and an id of another
     * organization get the same answer, so a reviewer does not learn that the other organization has the action.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2027-01-01
     * @param found      the proposed action as looked up, empty when the organization does not have it
     * @param proposalId the proposed action that was asked for
     * @return the proposed action
     * @throws NotFoundException if the proposed action was not found
     */
    public DutyActionProposal ensureProposalFound(Optional<DutyActionProposal> found, UUID proposalId) {
        // The organization of the reviewer has no such action.
        if (found.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionVerdictExceptionLogConstant.PROPOSAL_NOT_FOUND, proposalId,
                    ExceptionDomainKayaError.NOT_DUTY_ACTION_PROPOSAL_FOUND.getCode());
            throw new NotFoundException(ExceptionDomainKayaError.NOT_DUTY_ACTION_PROPOSAL_FOUND);
        }
        return found.get();
    }

    /**
     * Purpose:
     * Refuses a reviewer that is the agent of the run that proposed the action.
     *
     * Bigger picture:
     * No agent may approve its own proposal. The agent of a run never changes, so this holds even after the duty was
     * given to another agent.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param reviewerId   the agent that gives the verdict
     * @param agentOfRunId the agent of the run that proposed the action
     * @param proposalId   the proposed action that is judged
     * @throws ForbiddenException if both are the same agent
     */
    public void ensureReviewerIsNotAgentOfRun(UUID reviewerId, UUID agentOfRunId, UUID proposalId) {
        // The reviewer proposed this action itself.
        if (reviewerId.equals(agentOfRunId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionVerdictExceptionLogConstant.REVIEWER_NOT_ALLOWED, reviewerId, proposalId,
                    ExceptionDomainKayaError.SEC_DUTY_ACTION_VERDICT_OWN_PROPOSAL.getCode());
            throw new ForbiddenException(ExceptionDomainKayaError.SEC_DUTY_ACTION_VERDICT_OWN_PROPOSAL);
        }
    }

    /**
     * Purpose:
     * Refuses a reviewer that is the current agent of the duty.
     *
     * Bigger picture:
     * A duty can be given to another agent after the proposal, and that agent may not judge the actions of its own
     * duty either. A missing duty passes here: {@link #ensureDutyActive(Optional, UUID)} refuses it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param reviewerId the agent that gives the verdict
     * @param duty       the duty of the proposal as stored now, empty when it is gone
     * @param proposalId the proposed action that is judged
     * @throws ForbiddenException if the duty belongs to the reviewer
     */
    public void ensureReviewerIsNotAgentOfDuty(UUID reviewerId, Optional<Duty> duty, UUID proposalId) {
        // The reviewer would judge an action of its own duty.
        if (duty.isPresent() && reviewerId.equals(duty.get().getAgentUserId())) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionVerdictExceptionLogConstant.REVIEWER_NOT_ALLOWED, reviewerId, proposalId,
                    ExceptionDomainKayaError.SEC_DUTY_ACTION_VERDICT_OWN_PROPOSAL.getCode());
            throw new ForbiddenException(ExceptionDomainKayaError.SEC_DUTY_ACTION_VERDICT_OWN_PROPOSAL);
        }
    }

    /**
     * Purpose:
     * Refuses a verdict when the duty of the proposal is not {@link DutyStatus#ACTIVE} or is gone.
     *
     * Bigger picture:
     * Stopping a duty must also stop its proposed actions. The status is only right while the caller holds the lock on
     * the duty, because otherwise a stop can land after the check.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param duty       the duty of the proposal as stored now, empty when it is gone
     * @param proposalId the proposed action that is judged
     * @throws ConflictException if the duty is stopped, paused or gone
     */
    public void ensureDutyActive(Optional<Duty> duty, UUID proposalId) {
        // Only an active duty may still act.
        if (duty.isEmpty() || duty.get().getStatus() != DutyStatus.ACTIVE) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionVerdictExceptionLogConstant.VERDICT_NOT_ALLOWED, proposalId,
                    ExceptionDomainKayaError.STA_DUTY_ACTION_VERDICT_DUTY_NOT_ACTIVE.getCode());
            throw new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_VERDICT_DUTY_NOT_ACTIVE);
        }
    }

    /**
     * Purpose:
     * Refuses a second verdict on a proposed action, whatever it decides.
     *
     * Bigger picture:
     * The answer to whether it was judged is only right while the caller holds the lock on the duty, because otherwise
     * another verdict can be stored after the lookup.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param proposalId    the proposed action that is judged
     * @param alreadyJudged whether the proposed action already has a verdict
     * @throws ConflictException if the proposed action already has a verdict
     */
    public void ensureNotJudgedYet(UUID proposalId, boolean alreadyJudged) {
        // The first verdict stands.
        if (alreadyJudged) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionVerdictExceptionLogConstant.VERDICT_NOT_ALLOWED, proposalId,
                    ExceptionDomainKayaError.STA_DUTY_ACTION_ALREADY_JUDGED.getCode());
            throw new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_ALREADY_JUDGED);
        }
    }

    /**
     * Purpose:
     * Refuses a verdict that comes after the proposed action expired.
     *
     * Bigger picture:
     * A proposal without a verdict counts as refused once its window is over, so a late approval may not revive it. The
     * caller reads the time after it got the lock on the duty, so that waiting for the lock counts too.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param proposal the stored proposal that is judged
     * @param now      the current time, from the application clock
     * @throws ConflictException if the time for a verdict is over
     */
    public void ensureVerdictWindowOpen(DutyActionProposal proposal, Instant now) {
        // The action already expired as refused.
        if (proposal.isVerdictWindowOver(now)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DutyActionVerdictExceptionLogConstant.VERDICT_NOT_ALLOWED, proposal.getId(),
                    ExceptionDomainKayaError.STA_DUTY_ACTION_EXPIRED.getCode());
            throw new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_EXPIRED);
        }
    }
}
