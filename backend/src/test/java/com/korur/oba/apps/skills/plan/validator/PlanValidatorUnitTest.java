package com.korur.oba.apps.skills.plan.validator;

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
     * An approval on an AGENT plan has queued a run, so its withdrawal is refused with conflict SKL_PLN_006 naming the
     * feedback, and the refusal is logged at the validator layer first.
     */
    @Test
    void ensureAgentDecisionWithdrawable_approveOnAgentPlan_throws409() {
        Plan plan = plan(PlanKind.AGENT, PlanReviewState.APPROVED);
        PlanFeedback approval = feedback(plan, PlanFeedbackDecision.APPROVE);

        assertThatThrownBy(() -> validator.ensureAgentDecisionWithdrawable(plan, approval, admin.getId()))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_PLN_006");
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
     * A decision on an AGENT plan that is already APPROVED is refused with conflict SKL_PLN_005 naming the plan and
     * its review state, and the refusal is logged at the validator layer first.
     */
    @Test
    void ensureAgentPlanOpen_planAlreadyApproved_throws409() {
        Plan plan = plan(PlanKind.AGENT, PlanReviewState.APPROVED);
        PlanVersion version = PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(1).build();

        assertThatThrownBy(() -> validator.ensureAgentPlanOpen(admin, plan, version,
                PlanFeedbackDecision.REQUEST_CHANGES))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) -> {
                    assertThat(exception.getErrorCode()).isEqualTo("SKL_PLN_005");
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

    /** A version of the plan with the given number of lines. */
    private PlanVersion aVersionWithLines(Plan plan, int lineCount) {
        return PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(1).lineCount(lineCount).build();
    }

    /** A feedback on version 1 with the given decision and comment, on the whole version. */
    private PlanFeedbackRequest aFeedback(PlanFeedbackDecision decision, String comment) {
        return new PlanFeedbackRequest(1, decision, comment, null, null, null);
    }

    /** A comment on version 1 that points at the given lines; a null bound is left out. */
    private PlanFeedbackRequest aCommentOnLines(Integer lineStart, Integer lineEnd) {
        return new PlanFeedbackRequest(1, PlanFeedbackDecision.COMMENT, "Split this step", lineStart, lineEnd, null);
    }

    /** A session Skills received from a machine of the given user. */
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
                assertThat(exception.getErrorCode()).isEqualTo("SKL_PLN_001");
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
                assertThat(exception.getErrorCode()).isEqualTo("SKL_NF_001");
                assertThat(exception.getErrorValues())
                        .isEqualTo(Map.of("planId", plan.getId().toString(), "versionNumber", 5));
            });
        }
    }

    @Nested
    @DisplayName("Checking that a feedback carries a comment unless it approves")
    class EnsureCommentUnlessApproval {

        @Test
        @DisplayName("An approval may come without a comment")
        void approvalWithoutComment_passes() {
            // Arrange
            // An open plan, and an approval with no words.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanFeedbackRequest approval = aFeedback(PlanFeedbackDecision.APPROVE, null);

            // Act: the reviewer approves the plan.
            Throwable refusal = catchThrowable(() -> validator.ensureCommentUnlessApproval(admin.getId(), plan,
                    approval));

            // Assert: the approval is let through.
            assertThat(refusal).isNull();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanFeedbackDecision.class, names = {"REQUEST_CHANGES", "COMMENT"})
        @DisplayName("A request for changes or a comment without a comment is refused, asking for one")
        void requestForChangesOrCommentWithoutWords_isRefusedAskingForAComment(PlanFeedbackDecision decision) {
            // Arrange
            // An open plan, and feedback that says nothing about what to change.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanFeedbackRequest feedbackWithoutWords = aFeedback(decision, null);

            // Act: the reviewer sends the feedback.
            Throwable refusal = catchThrowable(() -> validator.ensureCommentUnlessApproval(admin.getId(), plan,
                    feedbackWithoutWords));

            // Assert: the feedback is refused as invalid, and the answer says a comment is needed.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_PLN_002");
                assertThat(exception.getErrorValues())
                        .isEqualTo(Map.of("comment", PlanConstant.COMMENT_REQUIRED_MESSAGE));
            });
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(PlanFeedbackDecision.class)
        @DisplayName("Feedback with a comment passes, whatever it decides")
        void feedbackWithAComment_passes(PlanFeedbackDecision decision) {
            // Arrange
            // An open plan, and feedback that says what to change.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanFeedbackRequest feedbackWithWords = aFeedback(decision, "Split step 3");

            // Act: the reviewer sends the feedback.
            Throwable refusal = catchThrowable(() -> validator.ensureCommentUnlessApproval(admin.getId(), plan,
                    feedbackWithWords));

            // Assert: the feedback is let through.
            assertThat(refusal).isNull();
        }
    }

    @Nested
    @DisplayName("Checking that the lines a feedback points at are lines of its version")
    class EnsureLinesWithinTheVersion {

        @Test
        @DisplayName("Feedback that names no lines speaks about the whole version and passes")
        void noLines_passes() {
            // Arrange
            // A version of ten lines, and a comment on the whole version.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanVersion version = aVersionWithLines(plan, 10);

            // Act: the reviewer comments on the whole version.
            Throwable refusal = catchThrowable(() -> validator.ensureLinesWithinTheVersion(admin.getId(), plan,
                    version, aCommentOnLines(null, null)));

            // Assert: the comment is let through.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A range in order that ends on the version's last line passes")
        void rangeEndingOnTheLastLine_passes() {
            // Arrange
            // A version of ten lines, and a comment on lines 3 to 10.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanVersion version = aVersionWithLines(plan, 10);

            // Act: the reviewer comments on lines 3 to 10.
            Throwable refusal = catchThrowable(() -> validator.ensureLinesWithinTheVersion(admin.getId(), plan,
                    version, aCommentOnLines(3, 10)));

            // Assert: the comment is let through.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A range without its first line is refused, naming the first line as missing")
        void rangeWithoutItsFirstLine_isRefusedNamingTheFirstLine() {
            // Arrange
            // A version of ten lines, and a comment that names only its last line.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanVersion version = aVersionWithLines(plan, 10);

            // Act: the reviewer comments up to line 4.
            Throwable refusal = catchThrowable(() -> validator.ensureLinesWithinTheVersion(admin.getId(), plan,
                    version, aCommentOnLines(null, 4)));

            // Assert: the comment is refused as invalid, naming the missing first line and the version's ten lines.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_PLN_002");
                assertThat(exception.getErrorValues())
                        .isEqualTo(Map.of("lineStart", PlanConstant.LINE_BOUNDS_PAIRED_MESSAGE, "lineCount", 10));
            });
        }

        @Test
        @DisplayName("A range without its last line is refused, naming the last line as missing")
        void rangeWithoutItsLastLine_isRefusedNamingTheLastLine() {
            // Arrange
            // A version of ten lines, and a comment that names only its first line.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanVersion version = aVersionWithLines(plan, 10);

            // Act: the reviewer comments from line 4.
            Throwable refusal = catchThrowable(() -> validator.ensureLinesWithinTheVersion(admin.getId(), plan,
                    version, aCommentOnLines(4, null)));

            // Assert: the comment is refused as invalid, naming the missing last line and the version's ten lines.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_PLN_002");
                assertThat(exception.getErrorValues())
                        .isEqualTo(Map.of("lineEnd", PlanConstant.LINE_BOUNDS_PAIRED_MESSAGE, "lineCount", 10));
            });
        }

        @Test
        @DisplayName("A range whose last line comes before its first is refused as out of order")
        void lastLineBeforeTheFirst_isRefusedAsOutOfOrder() {
            // Arrange
            // A version of ten lines, and a comment from line 5 back to line 3.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanVersion version = aVersionWithLines(plan, 10);

            // Act: the reviewer comments on lines 5 to 3.
            Throwable refusal = catchThrowable(() -> validator.ensureLinesWithinTheVersion(admin.getId(), plan,
                    version, aCommentOnLines(5, 3)));

            // Assert: the comment is refused as invalid, naming the last line as out of order.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_PLN_002");
                assertThat(exception.getErrorValues())
                        .isEqualTo(Map.of("lineEnd", PlanConstant.LINE_BOUNDS_ORDER_MESSAGE, "lineCount", 10));
            });
        }

        @Test
        @DisplayName("A range that runs past the version's last line is refused, naming the version's line count")
        void rangePastTheLastLine_isRefusedNamingTheLineCount() {
            // Arrange
            // A version of ten lines, and a comment on lines 8 to 11.
            Plan plan = aPlanWrittenBy(admin.getId(), null, PlanReviewState.OPEN, 1);
            PlanVersion version = aVersionWithLines(plan, 10);

            // Act: the reviewer comments on lines 8 to 11.
            Throwable refusal = catchThrowable(() -> validator.ensureLinesWithinTheVersion(admin.getId(), plan,
                    version, aCommentOnLines(8, 11)));

            // Assert: the comment is refused as invalid, naming the last line and the version's ten lines.
            assertThat(refusal).isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo("SKL_PLN_002");
                assertThat(exception.getErrorValues())
                        .isEqualTo(Map.of("lineEnd", PlanConstant.LINE_BOUNDS_RANGE_MESSAGE, "lineCount", 10));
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

        /**
         * A machine token's user approves from another user's session, which wrote the plan: the approval is refused
         * with {@link ExceptionSecurityError#INCORRECT_ROLE} and no error values, because a 403 tells the caller
         * nothing about the plan it may not approve.
         */
        @Test
        @DisplayName("A session of another user may not approve, even one that wrote the plan")
        void sessionOfAnotherUser_isRefusedAsAMissingRight() {
            // Arrange
            // Another user's session wrote the plan, and the token is the machine user's.
            UUID otherUserId = UUID.randomUUID();
            Session session = aSessionOf(otherUserId);
            Plan plan = aPlanWrittenBy(otherUserId, session.getId(), PlanReviewState.OPEN, 1);

            // Act: the machine's user approves from the other user's session.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanOfTheSession(aMachineOf(machineUserId), plan,
                    session));

            // Assert: the approval is refused as a missing right, and the refusal names nothing.
            assertThat(refusal).isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo(ExceptionSecurityError.INCORRECT_ROLE.getCode());
                assertThat(exception.getErrorValues()).isNull();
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

        /**
         * The user approves an {@link PlanKind#AGENT} plan in the terminal of the session its row names as the writer
         * of its latest version: the approval is refused with {@link ExceptionSecurityError#INCORRECT_ROLE} and no
         * error values, because an agent plan is decided in Skills only and a 403 tells the caller nothing about the plan.
         */
        @Test
        @DisplayName("An agent plan is never approved from a terminal, even when its row names the session as its latest")
        void agentPlanNamingTheSession_isRefusedAsAMissingRight() {
            // Arrange
            // An agent plan of the machine's user whose row names this session as the writer of its latest version.
            Session session = aSessionOf(machineUserId);
            Plan plan = Plan.builder().id(UUID.randomUUID()).kind(PlanKind.AGENT).userId(machineUserId)
                    .latestSessionId(session.getId()).reviewState(PlanReviewState.OPEN).latestVersionNumber(1).build();

            // Act: the user approves the plan in that session's terminal.
            Throwable refusal = catchThrowable(() -> validator.ensurePlanOfTheSession(aMachineOf(machineUserId), plan,
                    session));

            // Assert: the approval is refused as a missing right, and the refusal names nothing.
            assertThat(refusal).isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) -> {
                assertThat(exception.getErrorCode()).isEqualTo(ExceptionSecurityError.INCORRECT_ROLE.getCode());
                assertThat(exception.getErrorValues()).isNull();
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
                assertThat(exception.getErrorCode()).isEqualTo("SKL_PLN_007");
                assertThat(exception.getErrorValues())
                        .isEqualTo(Map.of("planId", plan.getId().toString(), "reviewState", state.name()));
            });
        }
    }
}
