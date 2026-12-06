package com.korur.oba.apps.kaya.plan.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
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
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class PlanValidatorUnitTest {

    @Mock
    private LoggingService loggingService;

    private PlanValidator validator;

    private final UUID agentUserId = UUID.randomUUID();
    private final User admin = User.builder().id(UUID.randomUUID()).build();

    @BeforeEach
    void setUp() {
        validator = new PlanValidator(loggingService);
    }

    private Plan plan(PlanKind kind, PlanReviewState state) {
        return Plan.builder().id(UUID.randomUUID()).kind(kind).userId(agentUserId).reviewState(state).build();
    }

    private PlanFeedback feedback(Plan plan, PlanFeedbackDecision decision) {
        return PlanFeedback.builder().id(UUID.randomUUID()).planId(plan.getId()).reviewerId(admin.getId())
                .decision(decision).build();
    }

    /**
     * An approval on an AGENT plan has queued a run, so its withdrawal is refused with conflict KAY_PLN_006 naming the
     * feedback, and the refusal is logged at the validator layer first.
     */
    @Test
    void ensureAgentDecisionWithdrawable_approveOnAgentPlan_throws409() {
        Plan plan = plan(PlanKind.AGENT, PlanReviewState.APPROVED);
        PlanFeedback approval = feedback(plan, PlanFeedbackDecision.APPROVE);

        assertThatThrownBy(() -> validator.ensureAgentDecisionWithdrawable(plan, approval, admin.getId()))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_PLN_006");
                    assertThat(exception.getErrorValues())
                            .isEqualTo(Map.of("feedbackId", approval.getId().toString()));
                });
        verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR), eq(PlanExceptionLogConstant.AGENT_DECISION_FINAL),
                any(Object[].class));
    }

    /**
     * A request for changes on an AGENT plan has queued a run as well, so its withdrawal is refused the same way.
     */
    @Test
    void ensureAgentDecisionWithdrawable_requestChangesOnAgentPlan_throws409() {
        Plan plan = plan(PlanKind.AGENT, PlanReviewState.CHANGES_REQUESTED);

        assertThatThrownBy(() -> validator.ensureAgentDecisionWithdrawable(plan,
                feedback(plan, PlanFeedbackDecision.REQUEST_CHANGES), admin.getId()))
                .isInstanceOf(ConflictException.class);
    }

    /**
     * A comment on an AGENT plan queued nothing, so it may be withdrawn and nothing is logged.
     */
    @Test
    void ensureAgentDecisionWithdrawable_commentOnAgentPlan_passes() {
        Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN);

        assertThatCode(() -> validator.ensureAgentDecisionWithdrawable(plan,
                feedback(plan, PlanFeedbackDecision.COMMENT), admin.getId())).doesNotThrowAnyException();
        verifyNoInteractions(loggingService);
    }

    /**
     * An approval on a SESSION plan queued no run, so it may be withdrawn.
     */
    @Test
    void ensureAgentDecisionWithdrawable_approveOnSessionPlan_passes() {
        Plan plan = plan(PlanKind.SESSION, PlanReviewState.APPROVED);

        assertThatCode(() -> validator.ensureAgentDecisionWithdrawable(plan,
                feedback(plan, PlanFeedbackDecision.APPROVE), admin.getId())).doesNotThrowAnyException();
    }

    /**
     * The agent that wrote an AGENT plan is refused a decision on it with INCORRECT_ROLE naming the plan, and the
     * refusal is logged at the validator layer first.
     */
    @Test
    void ensureNotOwnAgentDecision_theAgentOfThePlan_throws403() {
        Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN);
        User agent = User.builder().id(agentUserId).build();

        assertThatThrownBy(() -> validator.ensureNotOwnAgentDecision(agent, plan, PlanFeedbackDecision.APPROVE))
                .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ExceptionSecurityError.INCORRECT_ROLE.getCode());
                    assertThat(exception.getErrorValues()).isEqualTo(Map.of("planId", plan.getId().toString()));
                });
        verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                eq(PlanExceptionLogConstant.AGENT_PLAN_OWN_DECISION), any(Object[].class));
    }

    /**
     * Another user than the plan's agent passes this check; the admin role is checked apart.
     */
    @Test
    void ensureNotOwnAgentDecision_anotherUser_passes() {
        Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN);

        assertThatCode(() -> validator.ensureNotOwnAgentDecision(admin, plan, PlanFeedbackDecision.APPROVE))
                .doesNotThrowAnyException();
        verifyNoInteractions(loggingService);
    }

    /**
     * A decision on an AGENT plan that is already APPROVED is refused with conflict KAY_PLN_005 naming the plan and
     * its review state, and the refusal is logged at the validator layer first.
     */
    @Test
    void ensureAgentPlanOpen_planAlreadyApproved_throws409() {
        Plan plan = plan(PlanKind.AGENT, PlanReviewState.APPROVED);
        PlanVersion version = PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(1).build();

        assertThatThrownBy(() -> validator.ensureAgentPlanOpen(admin, plan, version,
                PlanFeedbackDecision.REQUEST_CHANGES))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("KAY_PLN_005");
                    assertThat(exception.getErrorValues()).isEqualTo(
                            Map.of("planId", plan.getId().toString(), "reviewState", "APPROVED"));
                });
        verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                eq(PlanExceptionLogConstant.AGENT_PLAN_ALREADY_DECIDED), any(Object[].class));
    }

    /**
     * A decision on an OPEN AGENT plan passes, since no decision has queued its run yet.
     */
    @Test
    void ensureAgentPlanOpen_openPlan_passes() {
        Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN);
        PlanVersion version = PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(1).build();

        assertThatCode(() -> validator.ensureAgentPlanOpen(admin, plan, version, PlanFeedbackDecision.APPROVE))
                .doesNotThrowAnyException();
        verifyNoInteractions(loggingService);
    }
}
