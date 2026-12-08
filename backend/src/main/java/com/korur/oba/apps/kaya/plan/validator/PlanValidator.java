package com.korur.oba.apps.kaya.plan.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.apps.kaya.plan.constant.PlanConstant;
import com.korur.oba.apps.kaya.plan.constant.PlanExceptionLogConstant;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanFeedback;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Refuses the decisions on a plan that its rules do not allow. On an {@link PlanKind#AGENT} plan: the withdrawal of a
 * decision that queued a run, a decision by the plan's own agent, and a second decision on a plan that is no longer
 * {@link PlanReviewState#OPEN}. On any plan: a decision on a version that does not exist or is no longer the latest.
 * From a session's terminal: an approval by anyone but the plan's own user in the session that wrote it, or of a plan
 * no longer waiting for it. Each refusal is logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class PlanValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlanValidator.class);

    private final PlanVersionRepository planVersionRepository;
    private final LoggingService loggingService;

    /**
     * Ensures the feedback is not an APPROVE or REQUEST_CHANGES on an AGENT plan, since that decision has
     * queued a run and so stays. A comment, and any feedback on a SESSION plan, may be withdrawn.
     *
     * @param plan     the plan the feedback was given on
     * @param feedback the feedback the caller withdraws
     * @param userId   the caller
     * @throws ConflictException PLN_AGENT_DECISION_FINAL naming the feedback
     */
    public void ensureAgentDecisionWithdrawable(Plan plan, PlanFeedback feedback, UUID userId) {
        if (plan.getKind() != PlanKind.AGENT || !PlanConstant.DECIDING_DECISIONS.contains(feedback.getDecision())) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.AGENT_DECISION_FINAL,
                feedback.getDecision(), feedback.getId(), plan.getId(), userId);
        throw new ConflictException(ExceptionDomainKayaError.PLN_AGENT_DECISION_FINAL,
                Map.of(PlanConstant.FIELD_FEEDBACK_ID, feedback.getId().toString()));
    }

    /**
     * Ensures the caller is not the agent that wrote the AGENT plan: an approval lets that agent change a
     * repository and a request for changes spends another of its plan runs.
     *
     * @param user     the caller
     * @param plan     the AGENT plan
     * @param decision the decision the caller gives
     * @throws ForbiddenException INCORRECT_ROLE naming the plan
     */
    public void ensureNotOwnAgentDecision(User user, Plan plan, PlanFeedbackDecision decision) {
        if (!user.getId().equals(plan.getUserId())) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.AGENT_PLAN_OWN_DECISION,
                decision, user.getId(), plan.getId());
        throw new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                Map.of(PlanConstant.FIELD_PLAN_ID, plan.getId().toString()));
    }

    /**
     * Ensures the AGENT plan is still OPEN, so a version is decided only once: the first decision has
     * queued its run.
     *
     * @param user     the caller
     * @param plan     the AGENT plan
     * @param version  the version the decision is given on
     * @param decision the decision the caller gives
     * @throws ConflictException PLN_AGENT_PLAN_DECIDED naming the plan and its review state
     */
    public void ensureAgentPlanOpen(User user, Plan plan, PlanVersion version, PlanFeedbackDecision decision) {
        if (plan.getReviewState() == PlanReviewState.OPEN) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.AGENT_PLAN_ALREADY_DECIDED,
                decision, user.getId(), plan.getId(), version.getNumber(), plan.getReviewState());
        throw new ConflictException(ExceptionDomainKayaError.PLN_AGENT_PLAN_DECIDED,
                Map.of(PlanConstant.FIELD_PLAN_ID, plan.getId().toString(),
                        PlanConstant.FIELD_REVIEW_STATE, plan.getReviewState().name()));
    }

    /**
     * Ensures a decision speaks about the latest version; an older version takes only comments, so a decision
     * never lands on content Claude has already replaced.
     *
     * @param userId   the caller
     * @param plan     the plan, locked
     * @param version  the version the decision is given on
     * @param decision the decision the caller gives
     * @throws ConflictException {@link ExceptionDomainKayaError#PLN_VERSION_NOT_LATEST} naming the version and the
     *         latest version
     */
    public void ensureDecisionOnLatestVersion(UUID userId, Plan plan, PlanVersion version, PlanFeedbackDecision decision) {
        // A comment may land on any version; a decision only on the latest one.
        if (isCommentOrDecisionOnTheLatestVersion(plan, version, decision)) {
            return;
        }
        // Record the decision on an older version, with the latest version, to explain the refusal.
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.DECISION_VERSION_NOT_LATEST,
                decision, plan.getId(), version.getNumber(), userId, plan.getLatestVersionNumber());
        // Refuse the decision and name the latest version, so the reviewer decides on that one instead.
        throw new ConflictException(ExceptionDomainKayaError.PLN_VERSION_NOT_LATEST,
                Map.of(PlanConstant.FIELD_VERSION_NUMBER, version.getNumber(),
                        PlanConstant.FIELD_LATEST_VERSION_NUMBER, plan.getLatestVersionNumber()));
    }

    /**
     * Ensures the plan has the version the caller names, and returns it: a decision is given on a version the
     * caller has read, so a version that does not exist answers as not found rather than landing on another one.
     *
     * @param userId        the caller
     * @param plan          the plan, locked
     * @param versionNumber the number of the version the caller names
     * @return the version
     * @throws NotFoundException {@link ExceptionDomainKayaError#NOT_PLAN_FOUND} naming the plan and the version number
     */
    public PlanVersion ensureVersionExists(UUID userId, Plan plan, int versionNumber) {
        // Read the version the caller names; a version the plan does not have is refused as not found.
        return planVersionRepository.findByPlanIdAndNumber(plan.getId(), versionNumber).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.VERSION_NOT_FOUND,
                    userId, versionNumber, plan.getId());
            return new NotFoundException(ExceptionDomainKayaError.NOT_PLAN_FOUND,
                    Map.of(PlanConstant.FIELD_PLAN_ID, plan.getId().toString(),
                            PlanConstant.FIELD_VERSION_NUMBER, versionNumber));
        });
    }

    /**
     * Ensures an approval from a session's terminal comes from the plan's own user, in the session that wrote the
     * plan's latest version: the person who read the plan in that session. An {@link PlanKind#AGENT} plan is decided in
     * Kaya only, by an {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#ADMIN} or
     * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#OWNER}, so it is refused even when a row
     * names the session as its latest.
     *
     * @param principal the machine token's principal
     * @param plan      the plan, locked
     * @param session   the session the approval was given in
     * @throws ForbiddenException {@link ExceptionSecurityError#INCORRECT_ROLE} naming the plan
     */
    public void ensurePlanOfTheSession(MachinePrincipal principal, Plan plan, Session session) {
        // The plan's own user may approve it, in their own session that wrote the plan's latest version.
        if (isPlanOfTheUserWrittenLastByTheSession(principal, plan, session)) {
            return;
        }
        // Record whose plan and which session the approval named, to explain the refusal.
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.SESSION_APPROVAL_NOT_OWN_PLAN,
                principal.userId(), plan.getId(), session.getSessionId(), plan.getUserId(), plan.getLatestSessionId());
        // Refuse the approval as a missing right, naming the plan.
        throw new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                Map.of(PlanConstant.FIELD_PLAN_ID, plan.getId().toString()));
    }

    /**
     * Ensures the plan still waits for its session's approval: it is {@link PlanReviewState#OPEN}, or already
     * {@link PlanReviewState#APPROVED}, which a repeated approval leaves as it is. A plan sent back for changes keeps
     * that verdict, and a {@link PlanReviewState#CLOSED} plan's session had ended, so neither takes an approval from a
     * terminal.
     *
     * @param principal the machine token's principal
     * @param plan      the plan, locked
     * @param sessionId the Claude Code session id the approval was given in
     * @throws ConflictException {@link ExceptionDomainKayaError#PLN_NOT_OPEN} naming the plan and its review state
     */
    public void ensureAwaitingSessionApproval(MachinePrincipal principal, Plan plan, String sessionId) {
        // An open plan waits for its verdict, and an approved plan takes a repeated approval as it is.
        if (isAwaitingSessionApproval(plan)) {
            return;
        }
        // Record the plan's state, to explain why the approval from the terminal was refused.
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.SESSION_APPROVAL_NOT_OPEN,
                principal.userId(), plan.getId(), sessionId, plan.getReviewState());
        // Refuse the approval and name the plan's state: the reviewer's verdict, or the end of its session, stands.
        throw new ConflictException(ExceptionDomainKayaError.PLN_NOT_OPEN,
                Map.of(PlanConstant.FIELD_PLAN_ID, plan.getId().toString(),
                        PlanConstant.FIELD_REVIEW_STATE, plan.getReviewState().name()));
    }

    /**
     * Whether the feedback may land on the version: a comment decides nothing, so it fits any version, while a
     * decision speaks about the content the reviewer read, which is the latest version only.
     */
    private static boolean isCommentOrDecisionOnTheLatestVersion(Plan plan, PlanVersion version,
            PlanFeedbackDecision decision) {
        // A comment may land on any version.
        if (decision == PlanFeedbackDecision.COMMENT) {
            return true;
        }
        // A decision lands only on the latest version.
        return version.getNumber() == plan.getLatestVersionNumber();
    }

    /**
     * Whether the plan still takes an approval from its session's terminal: it is {@link PlanReviewState#OPEN}, or
     * already {@link PlanReviewState#APPROVED}, which a repeated approval leaves as it is.
     */
    private static boolean isAwaitingSessionApproval(Plan plan) {
        // An open plan still waits for its verdict.
        if (plan.getReviewState() == PlanReviewState.OPEN) {
            return true;
        }
        // An approved plan takes a repeated approval; any other state is a verdict or an ended session.
        return plan.getReviewState() == PlanReviewState.APPROVED;
    }

    /**
     * Whether the session and the plan are both the machine user's, the plan is a {@link PlanKind#SPEC} or
     * {@link PlanKind#SESSION} plan, and the session wrote the plan's latest version.
     */
    private static boolean isPlanOfTheUserWrittenLastByTheSession(MachinePrincipal principal, Plan plan,
            Session session) {
        // An AGENT plan is decided in Kaya only, whatever session its row names.
        if (plan.getKind() == PlanKind.AGENT) {
            return false;
        }
        // A session of another user never approves, even one that names a plan of the machine's user.
        if (!session.getUserId().equals(principal.userId())) {
            return false;
        }
        // A plan of another user is never approved from this user's terminal.
        if (!plan.getUserId().equals(principal.userId())) {
            return false;
        }
        // Only the session that wrote the latest version showed the user what is approved.
        return session.getId().equals(plan.getLatestSessionId());
    }
}
