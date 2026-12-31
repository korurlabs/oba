package com.korur.oba.apps.kaya.dutyaction.validator;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.dutyaction.constant.DutyActionVerdictExceptionLogConstant;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves the checks of a verdict on a proposed action: what it must hold, whether the action exists, who may give it
 * and when the action can still be judged.
 *
 * Bigger picture:
 * A stored verdict can not be changed, so each refusal must happen before it, with its own error code. The reason is
 * untrusted text of an agent, so a refused one must stay out of the logs.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Rules of a verdict on a proposed duty action")
class DutyActionVerdictValidatorUnitTest {

    private static final String EMOJI = "\uD83D\uDE00";
    private static final String NO_BREAK_SPACE = "\u00A0";
    private static final String NUL = "\u0000";
    private static final String UNPAIRED_SURROGATE = "\uD83D";
    private static final String SENTENCE = "Sample verdict sentence";

    private final UUID proposalId = UUID.randomUUID();
    private final UUID reviewerId = UUID.randomUUID();

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyActionVerdictValidator dutyActionVerdictValidator;

    @Nested
    @DisplayName("Checking that a verdict has a decision")
    class EnsureDecisionGiven {

        @ParameterizedTest
        @EnumSource(DutyActionDecision.class)
        @DisplayName("Each decision is accepted without a log line")
        void givenDecision_passes(DutyActionDecision decision) {
            // Act and Assert: the verdict has a decision.
            assertThatCode(() -> dutyActionVerdictValidator.ensureDecisionGiven(proposalId, decision))
                    .doesNotThrowAnyException();
            Mockito.verifyNoInteractions(loggingService);
        }

        @Test
        @DisplayName("A verdict without a decision is refused with GEN_VAL_002, logged by id and code only")
        void missingDecision_isRefused() {
            // Act and Assert: the verdict is refused.
            assertThatThrownBy(() -> dutyActionVerdictValidator.ensureDecisionGiven(proposalId, null))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("GEN_VAL_002"));
            Mockito.verify(loggingService).info(LogPrefix.fromClass(DutyActionVerdictValidator.class),
                    LogLayer.VALIDATOR, DutyActionVerdictExceptionLogConstant.VERDICT_NOT_ALLOWED, proposalId,
                    "GEN_VAL_002");
            Mockito.verifyNoMoreInteractions(loggingService);
        }
    }

    @Nested
    @DisplayName("Checking that the action to judge was found")
    class EnsureProposalFound {

        @Test
        @DisplayName("A found action is returned without a log line")
        void foundProposal_isReturned() {
            // Arrange: the lookup found the action.
            DutyActionProposal proposal = DutyActionProposal.builder().id(proposalId).build();

            // Act: the check reads the lookup.
            DutyActionProposal found = dutyActionVerdictValidator.ensureProposalFound(Optional.of(proposal),
                    proposalId);

            // Assert: the caller gets the action.
            assertThat(found).isSameAs(proposal);
            Mockito.verifyNoInteractions(loggingService);
        }

        @Test
        @DisplayName("An action that was not found is refused with KAY_DTY_026, logged by id and code only")
        void missingProposal_isRefused() {
            // Act and Assert: the verdict is refused.
            assertThatThrownBy(() -> dutyActionVerdictValidator.ensureProposalFound(Optional.empty(), proposalId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_026"));
            Mockito.verify(loggingService).info(LogPrefix.fromClass(DutyActionVerdictValidator.class),
                    LogLayer.VALIDATOR, DutyActionVerdictExceptionLogConstant.PROPOSAL_NOT_FOUND, proposalId,
                    "KAY_DTY_026");
            Mockito.verifyNoMoreInteractions(loggingService);
        }
    }

    @Nested
    @DisplayName("Checking the reason of a verdict")
    class EnsureReasonStorable {

        private static List<Named<String>> refusedReasons() {
            return List.of(
                    Named.of("missing", null),
                    Named.of("empty", ""),
                    Named.of("only spaces", "   "),
                    Named.of("only no-break spaces", NO_BREAK_SPACE.repeat(3)),
                    Named.of("2001 characters", "a".repeat(2001)),
                    Named.of("a NUL inside", SENTENCE + NUL),
                    Named.of("an unpaired surrogate", SENTENCE + UNPAIRED_SURROGATE));
        }

        private static List<Named<String>> acceptedReasons() {
            return List.of(
                    Named.of("2000 emoji", EMOJI.repeat(2000)),
                    Named.of("line breaks", "First line\nSecond line\r\nThird line"));
        }

        private static List<Named<String>> refusedReasonsWithASentence() {
            return List.of(
                    Named.of("too long", SENTENCE + "a".repeat(2000)),
                    Named.of("a NUL inside", SENTENCE + NUL),
                    Named.of("an unpaired surrogate", SENTENCE + UNPAIRED_SURROGATE));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedReasons")
        @DisplayName("A reason that is missing, blank, too long or not storable is refused with its own code")
        void badReason_isRefusedWithItsOwnCode(String reason) {
            // Act and Assert: the reason is refused, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyActionVerdictValidator.ensureReasonStorable(proposalId, reason))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_021");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("acceptedReasons")
        @DisplayName("A reason of up to 2000 characters, with line breaks and emoji, is accepted")
        void storableReason_passes(String reason) {
            // Act and Assert: the verdict may be stored.
            assertThatCode(() -> dutyActionVerdictValidator.ensureReasonStorable(proposalId, reason))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedReasonsWithASentence")
        @DisplayName("A refused reason never reaches a log line")
        void refusedReason_staysOutOfTheLogs(String reason) {
            // Act: the reason is refused.
            assertThatThrownBy(() -> dutyActionVerdictValidator.ensureReasonStorable(proposalId, reason))
                    .isInstanceOf(ValidationException.class);

            // Assert: the refusal is logged, and nothing handed to the log holds the sentence of the reason.
            assertThat(Mockito.mockingDetails(loggingService).getInvocations()).isNotEmpty();
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(SENTENCE);
                }
            }
        }
    }

    @Nested
    @DisplayName("Checking the reviewer against the agent of the proposing run")
    class EnsureReviewerIsNotAgentOfRun {

        @Test
        @DisplayName("The agent of the run can not judge its own action")
        void agentOfTheRun_isRefused() {
            // Act and Assert: the reviewer is the agent of the run.
            assertThatThrownBy(() -> dutyActionVerdictValidator
                    .ensureReviewerIsNotAgentOfRun(reviewerId, reviewerId, proposalId))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_022");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @Test
        @DisplayName("Another agent may judge the action")
        void anotherAgent_passes() {
            // Act and Assert: the run belongs to another agent.
            assertThatCode(() -> dutyActionVerdictValidator
                    .ensureReviewerIsNotAgentOfRun(reviewerId, UUID.randomUUID(), proposalId))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Checking the reviewer against the current agent of the duty")
    class EnsureReviewerIsNotAgentOfDuty {

        @Test
        @DisplayName("The current agent of the duty can not judge its actions")
        void agentOfTheDuty_isRefused() {
            // Arrange: the duty belongs to the reviewer now.
            Optional<Duty> duty = Optional.of(Duty.builder().agentUserId(reviewerId).build());

            // Act and Assert: the reviewer is refused.
            assertThatThrownBy(() -> dutyActionVerdictValidator
                    .ensureReviewerIsNotAgentOfDuty(reviewerId, duty, proposalId))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_022");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @Test
        @DisplayName("An agent that does not hold the duty may judge its action")
        void anotherAgent_passes() {
            // Arrange: the duty belongs to another agent.
            Optional<Duty> duty = Optional.of(Duty.builder().agentUserId(UUID.randomUUID()).build());

            // Act and Assert: the reviewer passes.
            assertThatCode(() -> dutyActionVerdictValidator
                    .ensureReviewerIsNotAgentOfDuty(reviewerId, duty, proposalId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A missing duty is left to the check of the duty's status")
        void missingDuty_passes() {
            // Act and Assert: there is no agent to compare with.
            assertThatCode(() -> dutyActionVerdictValidator
                    .ensureReviewerIsNotAgentOfDuty(reviewerId, Optional.empty(), proposalId))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Checking that the duty still acts")
    class EnsureDutyActive {

        @Test
        @DisplayName("An action of an active duty may be judged")
        void activeDuty_passes() {
            // Arrange: a started duty.
            Optional<Duty> duty = Optional.of(Duty.builder().status(DutyStatus.ACTIVE).build());

            // Act and Assert: the duty passes.
            assertThatCode(() -> dutyActionVerdictValidator.ensureDutyActive(duty, proposalId))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = DutyStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("An action of a duty that is not active takes no verdict")
        void inactiveDuty_isRefused(DutyStatus status) {
            // Arrange: a duty that does not act.
            Optional<Duty> duty = Optional.of(Duty.builder().status(status).build());

            // Act and Assert: the verdict conflicts with the state of the duty.
            assertThatThrownBy(() -> dutyActionVerdictValidator.ensureDutyActive(duty, proposalId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_023");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @Test
        @DisplayName("An action of a duty that is gone takes no verdict")
        void missingDuty_isRefused() {
            // Act and Assert: there is no duty that could act.
            assertThatThrownBy(() -> dutyActionVerdictValidator.ensureDutyActive(Optional.empty(), proposalId))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_023");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }
    }

    @Nested
    @DisplayName("Checking that the action has no verdict yet")
    class EnsureNotJudgedYet {

        @Test
        @DisplayName("A judged action takes no second verdict")
        void judgedProposal_isRefused() {
            // Act and Assert: the first verdict stands.
            assertThatThrownBy(() -> dutyActionVerdictValidator.ensureNotJudgedYet(proposalId, true))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_024");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @Test
        @DisplayName("An action without a verdict may be judged")
        void unjudgedProposal_passes() {
            // Act and Assert: the action passes.
            assertThatCode(() -> dutyActionVerdictValidator.ensureNotJudgedYet(proposalId, false))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Checking that the time for a verdict is not over")
    class EnsureVerdictWindowOpen {

        private final Instant proposedAt = Instant.parse("2026-12-31T08:00:00Z");

        @Test
        @DisplayName("A verdict at the end of the 12 hours is too late")
        void atTheLimit_isRefused() {
            // Arrange: a stored proposal.
            DutyActionProposal proposal = aProposalMadeAt(proposedAt);

            // Act and Assert: exactly 12 hours later the action has expired.
            assertThatThrownBy(() -> dutyActionVerdictValidator
                    .ensureVerdictWindowOpen(proposal, proposedAt.plus(Duration.ofHours(12))))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("KAY_DTY_025");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }

        @Test
        @DisplayName("A verdict just before the end of the 12 hours is in time")
        void beforeTheLimit_passes() {
            // Arrange: a stored proposal.
            DutyActionProposal proposal = aProposalMadeAt(proposedAt);
            Instant justInTime = proposedAt.plus(Duration.ofHours(12)).minusMillis(1);

            // Act and Assert: the action can still be judged.
            assertThatCode(() -> dutyActionVerdictValidator.ensureVerdictWindowOpen(proposal, justInTime))
                    .doesNotThrowAnyException();
        }

        // The stored proposal of this test, created at the given time.
        private DutyActionProposal aProposalMadeAt(Instant createdAt) {
            return DutyActionProposal.builder().id(proposalId).createdAt(createdAt).build();
        }
    }
}
