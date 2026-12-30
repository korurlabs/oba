package com.korur.oba.apps.skills.plan.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.plan.constant.PlanConstant;
import com.korur.oba.apps.skills.plan.constant.PlanExceptionLogConstant;
import com.korur.oba.apps.skills.plan.dto.request.PlanFeedbackRequest;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanFeedback;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Refuses the decisions on a plan that its rules do not allow. On an {@link PlanKind#AGENT} plan: the withdrawal of a
 * decision that queued a run, a decision by the plan's own agent, and a second decision on a plan that is no longer
 * {@link PlanReviewState#OPEN}. On any plan: a decision on a version that does not exist or is no longer the latest,
 * and a feedback without the comment it needs or with lines its version does not have. From a session's terminal:
 * an approval by anyone but the plan's own user in the session that wrote it, or of a plan no longer waiting for it.
 * From the reviewer agent: a plan that is not an AGENT plan, and a version that is not one of the plan's.
 * Each refusal is logged before it is thrown.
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
        throw new ConflictException(ExceptionDomainSkillsError.PLN_AGENT_DECISION_FINAL,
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
        throw new ConflictException(ExceptionDomainSkillsError.PLN_AGENT_PLAN_DECIDED,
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
     * @throws ConflictException {@link ExceptionDomainSkillsError#PLN_VERSION_NOT_LATEST} naming the version and the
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
        throw new ConflictException(ExceptionDomainSkillsError.PLN_VERSION_NOT_LATEST,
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
     * @throws NotFoundException {@link ExceptionDomainSkillsError#NOT_PLAN_FOUND} naming the plan and the version number
     */
    public PlanVersion ensureVersionExists(UUID userId, Plan plan, int versionNumber) {
        // Read the version the caller names; a version the plan does not have is refused as not found.
        return planVersionRepository.findByPlanIdAndNumber(plan.getId(), versionNumber).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.VERSION_NOT_FOUND,
                    userId, versionNumber, plan.getId());
            return new NotFoundException(ExceptionDomainSkillsError.NOT_PLAN_FOUND,
                    Map.of(PlanConstant.FIELD_PLAN_ID, plan.getId().toString(),
                            PlanConstant.FIELD_VERSION_NUMBER, versionNumber));
        });
    }

    /**
     * Ensures the plan is an {@link PlanKind#AGENT} plan, the only kind the reviewer agent reads or decides. A
     * person's {@link PlanKind#SPEC} or {@link PlanKind#SESSION} plan answers as not found, so the reviewer agent
     * learns nothing of the plans people write.
     *
     * @param userId the reviewer agent
     * @param plan   the plan the reviewer agent names
     * @throws NotFoundException {@link ExceptionDomainSkillsError#NOT_PLAN_FOUND} naming the plan
     */
    public void ensureAgentPlan(UUID userId, Plan plan) {
        // An agent's plan is the one the reviewer agent reviews.
        if (plan.getKind() == PlanKind.AGENT) {
            return;
        }
        // Record which plan the reviewer agent named and its kind, to explain the refusal.
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.REVIEWER_AGENT_NOT_AGENT_PLAN,
                userId, plan.getId(), plan.getKind());
        // Answer as if the plan did not exist, the same answer a plan of another organization gets.
        throw new NotFoundException(ExceptionDomainSkillsError.NOT_PLAN_FOUND,
                Map.of(PlanConstant.FIELD_PLAN_ID, plan.getId().toString()));
    }

    /**
     * Ensures the plan has the version the caller names by its id, and returns it. The reviewer agent names the
     * version its review fire carried, so its verdict lands on the content it read; an id of another plan's version
     * answers as not found rather than landing on that plan.
     *
     * @param userId    the caller
     * @param plan      the plan
     * @param versionId the id of the version the caller names
     * @return the version
     * @throws NotFoundException {@link ExceptionDomainSkillsError#NOT_PLAN_FOUND} naming the plan and the version id
     */
    public PlanVersion ensureVersionOfThePlan(UUID userId, Plan plan, UUID versionId) {
        // Read the version only when it belongs to the plan; any other id is refused as not found.
        return planVersionRepository.findByIdAndPlanId(versionId, plan.getId()).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PlanExceptionLogConstant.REVIEWER_AGENT_VERSION_NOT_FOUND, userId, versionId, plan.getId());
            return new NotFoundException(ExceptionDomainSkillsError.NOT_PLAN_FOUND,
                    Map.of(PlanConstant.FIELD_PLAN_ID, plan.getId().toString(),
                            PlanConstant.FIELD_VERSION_ID, versionId.toString()));
        });
    }

    /**
     * Ensures a feedback carries a comment unless it approves: a {@link PlanFeedbackDecision#REQUEST_CHANGES} or a
     * {@link PlanFeedbackDecision#COMMENT} tells the plan's author what to change, while an
     * {@link PlanFeedbackDecision#APPROVE} may stand on its own.
     *
     * @param userId  the reviewer
     * @param plan    the plan the feedback is given on
     * @param request the feedback the reviewer gives
     * @throws ValidationException {@link ExceptionDomainSkillsError#PLN_FEEDBACK_INVALID} naming the missing comment
     */
    public void ensureCommentUnlessApproval(UUID userId, Plan plan, PlanFeedbackRequest request) {
        // An approval may come without words; any other feedback carries the comment it is about.
        if (isApprovalOrCommented(request)) {
            return;
        }
        // Record which feedback came without a comment, to explain the refusal.
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.FEEDBACK_COMMENT_MISSING,
                request.decision(), plan.getId(), userId);
        // Refuse the feedback and tell the reviewer that it needs a comment.
        throw new ValidationException(ExceptionDomainSkillsError.PLN_FEEDBACK_INVALID,
                Map.of(PlanConstant.FIELD_COMMENT, PlanConstant.COMMENT_REQUIRED_MESSAGE));
    }

    /**
     * Ensures the lines a feedback points at are lines of its version: both bounds, the last not before the first,
     * and the last within the version's line count. A feedback that names no lines speaks about the whole version
     * and passes. A range is checked against the version the reviewer read, so it never points past that content.
     *
     * @param userId  the reviewer
     * @param plan    the plan the feedback is given on
     * @param version the version the feedback is given on
     * @param request the feedback the reviewer gives
     * @throws ValidationException {@link ExceptionDomainSkillsError#PLN_FEEDBACK_INVALID} naming the bound at fault with
     *         the rule it breaks, and the version's line count
     */
    public void ensureLinesWithinTheVersion(UUID userId, Plan plan, PlanVersion version, PlanFeedbackRequest request) {
        // Feedback on the whole version, or on lines the version has, is accepted.
        if (isWholeVersionOrLinesWithinIt(version, request.lineStart(), request.lineEnd())) {
            return;
        }
        // Record the lines the feedback named and the version's length, to explain the refusal.
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.FEEDBACK_LINES_INVALID,
                plan.getId(), version.getNumber(), userId, request.lineStart(), request.lineEnd(),
                version.getLineCount());
        // Refuse the feedback, naming the bound at fault and the line count, so the reviewer can fix the range.
        throw new ValidationException(ExceptionDomainSkillsError.PLN_FEEDBACK_INVALID,
                buildLineRangeRefusal(version, request.lineStart(), request.lineEnd()));
    }

    /**
     * Ensures an approval from a session's terminal comes from the plan's own user, in the session that wrote the
     * plan's latest version: the person who read the plan in that session. An {@link PlanKind#AGENT} plan is decided in
     * Skills only, by an {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#ADMIN} or
     * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#OWNER}, so it is refused even when a row
     * names the session as its latest.
     *
     * @param principal the machine token's principal
     * @param plan      the plan, locked
     * @param session   the session the approval was given in
     * @throws ForbiddenException {@link ExceptionSecurityError#INCORRECT_ROLE}, with no error values: a refusal of a
     *                            right tells the caller nothing more, and the warning names the plan
     */
    public void ensurePlanOfTheSession(MachinePrincipal principal, Plan plan, Session session) {
        // The plan's own user may approve it, in their own session that wrote the plan's latest version.
        if (isPlanOfTheUserWrittenLastByTheSession(principal, plan, session)) {
            return;
        }
        // Record whose plan and which session the approval named, to explain the refusal.
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PlanExceptionLogConstant.SESSION_APPROVAL_NOT_OWN_PLAN,
                principal.userId(), plan.getId(), session.getSessionId(), plan.getUserId(), plan.getLatestSessionId());
        // Refuse the approval as a missing right; the warning above names the plan.
        throw new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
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
     * @throws ConflictException {@link ExceptionDomainSkillsError#PLN_NOT_OPEN} naming the plan and its review state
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
        throw new ConflictException(ExceptionDomainSkillsError.PLN_NOT_OPEN,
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
     * Whether the feedback may come as it is: an {@link PlanFeedbackDecision#APPROVE} needs no words, and any other
     * feedback carries a comment.
     */
    private static boolean isApprovalOrCommented(PlanFeedbackRequest request) {
        // An approval may stand on its own.
        if (request.decision() == PlanFeedbackDecision.APPROVE) {
            return true;
        }
        // A request for changes or a comment needs the reviewer's words.
        return request.comment() != null;
    }

    /**
     * Whether the feedback names no lines, so it speaks about the whole version, or names both bounds in order and
     * ending within the version's lines.
     */
    private static boolean isWholeVersionOrLinesWithinIt(PlanVersion version, Integer lineStart, Integer lineEnd) {
        // Feedback on the whole version names no lines.
        if (lineStart == null && lineEnd == null) {
            return true;
        }
        // A range needs both its first and its last line.
        if (lineStart == null || lineEnd == null) {
            return false;
        }
        // The last line may not come before the first.
        if (lineEnd < lineStart) {
            return false;
        }
        // The range ends within the version's lines.
        return lineEnd <= version.getLineCount();
    }

    /**
     * The error values of a line range that {@link #isWholeVersionOrLinesWithinIt} refused: the bound at fault with
     * the rule it breaks, and the version's line count, so the reviewer sees how far a range may reach.
     */
    private static Map<String, Object> buildLineRangeRefusal(PlanVersion version, Integer lineStart, Integer lineEnd) {
        Map<String, Object> lineRangeRefusal = new HashMap<>();
        // Every refusal names the version's line count.
        lineRangeRefusal.put(PlanConstant.FIELD_LINE_COUNT, version.getLineCount());
        // A range without its first line names the first line as missing.
        if (lineStart == null) {
            lineRangeRefusal.put(PlanConstant.FIELD_LINE_START, PlanConstant.LINE_BOUNDS_PAIRED_MESSAGE);
            return lineRangeRefusal;
        }
        // A range without its last line names the last line as missing.
        if (lineEnd == null) {
            lineRangeRefusal.put(PlanConstant.FIELD_LINE_END, PlanConstant.LINE_BOUNDS_PAIRED_MESSAGE);
            return lineRangeRefusal;
        }
        // A last line before the first is out of order.
        if (lineEnd < lineStart) {
            lineRangeRefusal.put(PlanConstant.FIELD_LINE_END, PlanConstant.LINE_BOUNDS_ORDER_MESSAGE);
            return lineRangeRefusal;
        }
        // Any other refused range ends after the version's last line.
        lineRangeRefusal.put(PlanConstant.FIELD_LINE_END, PlanConstant.LINE_BOUNDS_RANGE_MESSAGE);
        return lineRangeRefusal;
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
        // An AGENT plan is decided in Skills only, whatever session its row names.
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
