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
import com.korur.oba.apps.kaya.plan.constant.PlanConstant;
import com.korur.oba.apps.kaya.plan.constant.PlanExceptionLogConstant;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanFeedback;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Refuses the decisions on an AGENT plan that would queue a run twice or let the agent decide its own
 * plan: the withdrawal of a decision that queued a run, a decision by the plan's own agent, and a second
 * decision on a plan that is no longer OPEN. Each refusal is logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class PlanValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlanValidator.class);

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
}
