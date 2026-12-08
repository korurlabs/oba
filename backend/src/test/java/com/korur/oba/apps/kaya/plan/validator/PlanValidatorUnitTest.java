package com.korur.oba.apps.kaya.plan.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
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
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class PlanValidatorUnitTest {

    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private LoggingService loggingService;

    private PlanValidator validator;

    private final UUID agentUserId = UUID.randomUUID();
    private final User admin = User.builder().id(UUID.randomUUID()).build();

    @BeforeEach
    void setUp() {
        validator = new PlanValidator(planVersionRepository, loggingService);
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

    /** A plan of the given state and latest version, written last by the given session of the given user. */
    private Plan aPlanWrittenBy(UUID userId, UUID latestSessionId, PlanReviewState state, int latestVersionNumber) {
        return Plan.builder().id(UUID.randomUUID()).kind(PlanKind.SESSION).userId(userId)
                .latestSessionId(latestSessionId).reviewState(state).latestVersionNumber(latestVersionNumber).build();
    }

    /** A version of the plan with the given number. */
    private PlanVersion aVersion(Plan plan, int number) {
        return PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(number).build();
    }

    /** A session Kaya received from a machine of the given user. */
    private Session aSessionOf(UUID userId) {
        return Session.builder().id(UUID.randomUUID()).sessionId("session-" + UUID.randomUUID()).userId(userId).build();
    }

    /** The principal of a machine token of the given user. */
    private MachinePrincipal aMachineOf(UUID userId) {
        return new MachinePrincipal(UUID.randomUUID(), userId, UUID.randomUUID(), UUID.randomUUID(), "laptop");
    }

    @Nested
    @DisplayName("Checking that a decision speaks about the latest version")
    class EnsureDecisionOnLatestVersion {

        @Test
        @DisplayName("A decision on the latest version passes")
        void decisionOnTheLatestVersion_passes() {
            // Arrange
            // A plan at version 2, approved on version 2.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 2);
            PlanVersion latestVersion = aVersion(plan, 2);

            // Act: the reviewer approves the latest version.
            Throwable refusal = catchThrowable(() -> validator.ensureDecisionOnLatestVersion(admin.getId(), plan,
                    latestVersion, PlanFeedbackDecision.APPROVE));

            // Assert: the approval is let through.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanFeedbackDecision.class, names = {"APPROVE", "REQUEST_CHANGES"})
        @DisplayName("A decision on an older version is refused, naming the version and the latest version")
        void decisionOnAnOlderVersion_isRefusedNamingTheLatestVersion(PlanFeedbackDecision decision) {
            // Arrange
            // A plan at version 2, decided on version 1, which Claude has already replaced.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 2);
            PlanVersion olderVersion = aVersion(plan, 1);

            // Act: the reviewer decides on the older version.
            Throwable refusal = catchThrowable(() -> validator.ensureDecisionOnLatestVersion(admin.getId(), plan,
                    olderVersion, decision));

            // Assert: the decision is refused as a conflict that names both versions.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("KAY_PLN_001");
                assertThat(exception.getErrorValues()).isEqualTo(Map.of("versionNumber", 1, "latestVersionNumber", 2));
            });
        }

        @Test
        @DisplayName("A comment on an older version passes, since a comment decides nothing")
        void commentOnAnOlderVersion_passes() {
            // Arrange
            // A plan at version 2, commented on version 1.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 2);
            PlanVersion olderVersion = aVersion(plan, 1);

            // Act: the reviewer comments on the older version.
            Throwable refusal = catchThrowable(() -> validator.ensureDecisionOnLatestVersion(admin.getId(), plan,
                    olderVersion, PlanFeedbackDecision.COMMENT));

            // Assert: the comment is let through.
            assertThat(refusal).isNull();
        }
    }

    @Nested
    @DisplayName("Checking that the named version of a plan exists")
    class EnsureVersionExists {

        @Test
        @DisplayName("A version the plan has is returned")
        void versionOfThePlan_isReturned() {
            // Arrange
            // The plan has a version 1.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanVersion firstVersion = aVersion(plan, 1);
            when(planVersionRepository.findByPlanIdAndNumber(plan.getId(), 1)).thenReturn(Optional.of(firstVersion));

            // Act: the caller names version 1.
            PlanVersion namedVersion = validator.ensureVersionExists(admin.getId(), plan, 1);

            // Assert: that version comes back.
            assertThat(namedVersion).isSameAs(firstVersion);
        }

        @Test
        @DisplayName("A version the plan does not have is refused as not found, naming the plan and the number")
        void versionThePlanDoesNotHave_isRefusedAsNotFound() {
            // Arrange
            // The plan has no version 5.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            when(planVersionRepository.findByPlanIdAndNumber(plan.getId(), 5)).thenReturn(Optional.empty());

            // Act: the caller names version 5.
            Throwable refusal = catchThrowable(() -> validator.ensureVersionExists(admin.getId(), plan, 5));

            // Assert: the caller is told the version was not found, with the plan and the number.
            assertThat(refusal).isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("KAY_NF_001");
                assertThat(exception.getErrorValues())
                        .isEqualTo(Map.of("planId", plan.getId().toString(), "versionNumber", 5));
            });
        }
    }

    @Nested
    @DisplayName("Checking that an approval from a terminal comes from the plan's own session")
    class EnsurePlanOfTheSession {

        private final UUID machineUserId = UUID.randomUUID();

        @Test
        @DisplayName("The plan's own user, in the session that wrote its latest version, may approve it")
        void ownPlanFromTheSessionThatWroteIt_passes() {
            // Arrange
            // The machine's user wrote the plan's latest version in this session.
            Session session = aSessionOf(machineUserId);
            Plan plan = aPlanWrittenBy(machineUserId, session.getId(), PlanReviewState.OPEN, 1);

            // Act: the user approves the plan in that session's terminal.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanOfTheSession(aMachineOf(machineUserId), plan,
                    session));

            // Assert: the approval is let through.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A session of another user may not approve, even one that wrote the plan")
        void sessionOfAnotherUser_isRefusedNamingThePlan() {
            // Arrange
            // Another user's session wrote the plan, and the token is the machine user's.
            UUID otherUserId = UUID.randomUUID();
            Session session = aSessionOf(otherUserId);
            Plan plan = aPlanWrittenBy(otherUserId, session.getId(), PlanReviewState.OPEN, 1);

            // Act: the machine's user approves from the other user's session.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanOfTheSession(aMachineOf(machineUserId), plan,
                    session));

            // Assert: the approval is refused as a missing right, naming the plan.
            assertThat(refusal).isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo(ExceptionSecurityError.INCORRECT_ROLE.getCode());
                assertThat(exception.getErrorValues()).isEqualTo(Map.of("planId", plan.getId().toString()));
            });
        }

        @Test
        @DisplayName("The user's own session may not approve a plan whose latest version another user wrote")
        void planOfAnotherUser_isRefused() {
            // Arrange
            // The session is the machine user's, but the plan's latest version belongs to another user.
            Session session = aSessionOf(machineUserId);
            Plan plan = aPlanWrittenBy(UUID.randomUUID(), session.getId(), PlanReviewState.OPEN, 1);

            // Act: the machine's user approves the other user's plan.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanOfTheSession(aMachineOf(machineUserId), plan,
                    session));

            // Assert: the approval is refused as a missing right.
            assertThat(refusal).isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("A session may not approve a plan whose latest version another session wrote")
        void latestVersionFromAnotherSession_isRefused() {
            // Arrange
            // A later session of the user wrote the latest version, and the approval comes from an earlier one.
            Session earlierSession = aSessionOf(machineUserId);
            Plan plan = aPlanWrittenBy(machineUserId, UUID.randomUUID(), PlanReviewState.OPEN, 2);

            // Act: the user approves from the earlier session.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanOfTheSession(aMachineOf(machineUserId), plan,
                    earlierSession));

            // Assert: the approval is refused as a missing right.
            assertThat(refusal).isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("An agent plan is never approved from a terminal: no session wrote it")
        void agentPlan_isRefused() {
            // Arrange
            // An agent plan of the machine's user, written from a ticket and not by a session.
            Session session = aSessionOf(machineUserId);
            Plan plan = Plan.builder().id(UUID.randomUUID()).kind(PlanKind.AGENT).userId(machineUserId)
                    .reviewState(PlanReviewState.OPEN).latestVersionNumber(1).build();

            // Act: the agent's machine approves the plan from a session.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanOfTheSession(aMachineOf(machineUserId), plan,
                    session));

            // Assert: the approval is refused as a missing right.
            assertThat(refusal).isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("An agent plan is never approved from a terminal, even when its row names the session as its latest")
        void agentPlanNamingTheSession_isRefusedNamingThePlan() {
            // Arrange
            // An agent plan of the machine's user whose row names this session as the writer of its latest version.
            Session session = aSessionOf(machineUserId);
            Plan plan = Plan.builder().id(UUID.randomUUID()).kind(PlanKind.AGENT).userId(machineUserId)
                    .latestSessionId(session.getId()).reviewState(PlanReviewState.OPEN).latestVersionNumber(1).build();

            // Act: the user approves the plan in that session's terminal.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanOfTheSession(aMachineOf(machineUserId), plan,
                    session));

            // Assert: the approval is refused as a missing right, naming the plan.
            assertThat(refusal).isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo(ExceptionSecurityError.INCORRECT_ROLE.getCode());
                assertThat(exception.getErrorValues()).isEqualTo(Map.of("planId", plan.getId().toString()));
            });
        }
    }

    @Nested
    @DisplayName("Checking that a plan still waits for its session's approval")
    class EnsureAwaitingSessionApproval {

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanReviewState.class, names = {"OPEN", "APPROVED"})
        @DisplayName("An open plan waits for the approval, and an approved one takes a repeated approval")
        void openOrApprovedPlan_passes(PlanReviewState state) {
            // Arrange
            // A plan that is open or already approved.
            Plan plan = aPlanWrittenBy(admin.getId(), UUID.randomUUID(), state, 1);

            // Act: the plan's user approves it from the terminal.
            Throwable refusal = catchThrowable(() -> validator.ensureAwaitingSessionApproval(aMachineOf(admin.getId()),
                    plan, "session-1"));

            // Assert: the approval is let through.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanReviewState.class, names = {"CHANGES_REQUESTED", "CLOSED"})
        @DisplayName("A plan sent back for changes or closed is refused, naming the plan and its state")
        void sentBackOrClosedPlan_isRefusedNamingItsState(PlanReviewState state) {
            // Arrange
            // A reviewer sent the plan back, or its session ended before anyone decided it.
            Plan plan = aPlanWrittenBy(admin.getId(), UUID.randomUUID(), state, 1);

            // Act: the plan's user approves it from the terminal.
            Throwable refusal = catchThrowable(() -> validator.ensureAwaitingSessionApproval(aMachineOf(admin.getId()),
                    plan, "session-1"));

            // Assert: the approval is refused as a conflict that names the plan's state.
            assertThat(refusal).isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("KAY_PLN_007");
                assertThat(exception.getErrorValues())
                        .isEqualTo(Map.of("planId", plan.getId().toString(), "reviewState", state.name()));
            });
        }
    }
}
