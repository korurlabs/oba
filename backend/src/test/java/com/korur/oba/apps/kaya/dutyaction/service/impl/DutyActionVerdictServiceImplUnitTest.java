package com.korur.oba.apps.kaya.dutyaction.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionVerdictRepository;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;
import com.korur.oba.apps.kaya.dutyaction.validator.DutyActionVerdictValidator;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;

/**
 * Purpose:
 * Proves that an allowed verdict is stored for the organization of the proposal with its reason unchanged, that every
 * refusal stores nothing, and that the duty is locked before it is read and before its verdicts are looked up.
 *
 * Bigger picture:
 * The checks themselves have their own tests; this one covers how the service joins them. That a verdict really waits
 * for a stop or for another verdict can only be proven against PostgreSQL.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Giving a verdict on a proposed duty action")
class DutyActionVerdictServiceImplUnitTest {

    private static final DutyActionDecision DECISION = DutyActionDecision.APPROVED;
    // Spaces and a line break around the text show that nothing is trimmed.
    private static final String REASON_WITH_SPACES = "  " + DutyActionVerdictFixture.REASON + " \n";
    private static final Map<String, String> VALUES = DutyActionProposalFixture.sampleValues();
    private static final Instant NOW = Instant.parse("2026-12-31T08:00:00Z");

    private final UUID proposalId = UUID.randomUUID();
    // The reviewer works in another organization than the proposal, so the test sees where a stored value comes from.
    private final User reviewer = User.builder().id(UUID.randomUUID())
            .agentDetail(UserAgentDetail.builder().organizationId(UUID.randomUUID()).build()).build();
    private final DutyActionProposal proposal = DutyActionProposal.builder().id(proposalId)
            .organizationId(UUID.randomUUID()).dutyId(UUID.randomUUID()).runId(UUID.randomUUID()).actionValues(VALUES)
            .reason(DutyActionProposalFixture.REASON).expectation(DutyActionProposalFixture.EXPECTATION).build();
    private final AgentRun proposingRun = AgentRun.builder().id(proposal.getRunId())
            .agentUserId(UUID.randomUUID()).build();
    private final Optional<Duty> duty = Optional.of(Duty.builder().id(proposal.getDutyId()).build());
    // The verdict as the save returns it with its id.
    private final DutyActionVerdict storedVerdict = DutyActionVerdict.builder().id(UUID.randomUUID())
            .proposalId(proposalId).reviewerAgentUserId(reviewer.getId()).reason(REASON_WITH_SPACES).build();

    @Mock
    private DutyActionVerdictRepository dutyActionVerdictRepository;
    @Mock
    private DutyActionProposalRepository dutyActionProposalRepository;
    @Mock
    private DutyActionVerdictValidator dutyActionVerdictValidator;
    @Mock
    private AgentReviewValidator agentReviewValidator;
    @Mock
    private AgentRunQueryService agentRunQueryService;
    @Mock
    private DutyQueryService dutyQueryService;
    @Mock
    private Clock clock;
    // Takes the log lines; the tests only check that no content is in them.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyActionVerdictServiceImpl dutyActionVerdictService;

    // The organization of the reviewer has the proposal.
    private void aProposalThatIsFound() {
        Optional<DutyActionProposal> found = Optional.of(proposal);
        when(dutyActionProposalRepository.findByIdAndOrganizationId(proposalId,
                reviewer.getAgentDetail().getOrganizationId())).thenReturn(found);
        when(dutyActionVerdictValidator.ensureProposalFound(found, proposalId)).thenReturn(proposal);
    }

    // The proposal and the run that made it are found.
    private void aProposalAndItsRun() {
        aProposalThatIsFound();
        when(agentRunQueryService.getRunOfOrganization(proposal.getOrganizationId(), proposal.getRunId()))
                .thenReturn(proposingRun);
    }

    // The duty of the proposal can be locked and is read.
    private void aProposalOfALockedDuty() {
        aProposalAndItsRun();
        when(dutyQueryService.lockDuty(proposal.getOrganizationId(), proposal.getDutyId())).thenReturn(true);
        when(dutyQueryService.findDuty(proposal.getOrganizationId(), proposal.getDutyId())).thenReturn(duty);
    }

    // Every check passes and the verdict can be saved.
    private void anAllowedVerdict() {
        aProposalOfALockedDuty();
        when(clock.instant()).thenReturn(NOW);
        when(dutyActionVerdictRepository.saveAndFlush(any(DutyActionVerdict.class))).thenReturn(storedVerdict);
    }

    @Nested
    @DisplayName("Judging a proposed action as the reviewer agent")
    class GiveVerdict {

        @ParameterizedTest
        @EnumSource(DutyActionDecision.class)
        @DisplayName("The verdict belongs to the organization of the proposal and keeps its reason")
        void allowedVerdict_isStoredForTheProposalWithUnchangedReason(DutyActionDecision decision) {
            // Arrange: the action may be judged.
            anAllowedVerdict();

            // Act: the reviewer gives its verdict.
            DutyActionVerdict verdict = dutyActionVerdictService.giveVerdict(reviewer, proposalId, decision,
                    REASON_WITH_SPACES);

            // Assert
            // The saved verdict names the proposal, its organization and the reviewer, with decision and reason given.
            ArgumentCaptor<DutyActionVerdict> newVerdict = ArgumentCaptor.forClass(DutyActionVerdict.class);
            verify(dutyActionVerdictRepository).saveAndFlush(newVerdict.capture());
            assertThat(newVerdict.getValue()).usingRecursiveComparison().isEqualTo(DutyActionVerdict.builder()
                    .proposalId(proposalId).organizationId(proposal.getOrganizationId())
                    .reviewerAgentUserId(reviewer.getId()).decision(decision).reason(REASON_WITH_SPACES).build());
            // The caller gets the verdict as it was stored.
            assertThat(verdict).isSameAs(storedVerdict);
        }

        @Test
        @DisplayName("The duty is locked before it is read, and the verdicts and the time are read after the lock")
        void allowedVerdict_isCheckedInASafeOrder() {
            // Arrange: the action may be judged.
            anAllowedVerdict();

            // Act: the reviewer gives its verdict.
            dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION, REASON_WITH_SPACES);

            // Assert: each step comes after the one it depends on.
            InOrder order = inOrder(agentReviewValidator, dutyActionVerdictValidator, dutyActionProposalRepository,
                    agentRunQueryService, dutyQueryService, dutyActionVerdictRepository, clock);
            order.verify(agentReviewValidator).ensureReviewerAgent(reviewer);
            order.verify(dutyActionVerdictValidator).ensureDecisionGiven(proposalId, DECISION);
            order.verify(dutyActionVerdictValidator).ensureReasonStorable(proposalId, REASON_WITH_SPACES);
            order.verify(dutyActionProposalRepository).findByIdAndOrganizationId(proposalId,
                    reviewer.getAgentDetail().getOrganizationId());
            order.verify(agentRunQueryService).getRunOfOrganization(proposal.getOrganizationId(), proposal.getRunId());
            order.verify(dutyActionVerdictValidator).ensureReviewerIsNotAgentOfRun(reviewer.getId(),
                    proposingRun.getAgentUserId(), proposalId);
            order.verify(dutyQueryService).lockDuty(proposal.getOrganizationId(), proposal.getDutyId());
            order.verify(dutyQueryService).findDuty(proposal.getOrganizationId(), proposal.getDutyId());
            order.verify(dutyActionVerdictValidator).ensureReviewerIsNotAgentOfDuty(reviewer.getId(), duty,
                    proposalId);
            order.verify(dutyActionVerdictValidator).ensureDutyActive(duty, proposalId);
            order.verify(dutyActionVerdictRepository).existsByProposalId(proposalId);
            order.verify(dutyActionVerdictValidator).ensureNotJudgedYet(proposalId, false);
            order.verify(clock).instant();
            order.verify(dutyActionVerdictValidator).ensureVerdictWindowOpen(proposal, NOW);
            order.verify(dutyActionVerdictRepository).saveAndFlush(any(DutyActionVerdict.class));
            // The duty is read only once, so no read before the lock can hand a stale status to the checks.
            verify(dutyQueryService).findDuty(any(), any());
        }

        @Test
        @DisplayName("A caller that is not the reviewer agent is refused before anything is read")
        void notTheReviewer_readsNothing() {
            // Arrange: the caller is refused.
            doThrow(new ForbiddenException(ExceptionDomainKayaError.AGW_REVIEW_NOT_REVIEWER_AGENT))
                    .when(agentReviewValidator).ensureReviewerAgent(reviewer);

            // Act and Assert: the caller gets the refusal, and nothing else was asked.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(ForbiddenException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_AGW_045");
            verifyNoInteractions(dutyActionVerdictValidator, dutyActionProposalRepository,
                    dutyActionVerdictRepository, agentRunQueryService, dutyQueryService, clock);
        }

        @Test
        @DisplayName("A verdict without a decision reads, locks and saves nothing")
        void missingDecision_readsNothing() {
            // Arrange: the missing decision is refused.
            doThrow(new ValidationException(ExceptionValidationError.FIELD_IS_NULL))
                    .when(dutyActionVerdictValidator).ensureDecisionGiven(proposalId, null);

            // Act and Assert: the reviewer gets the refusal, and nothing was touched.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, null,
                    REASON_WITH_SPACES))
                    .isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("errorCode", "GEN_VAL_002");
            verifyNoInteractions(dutyActionProposalRepository, dutyActionVerdictRepository, agentRunQueryService,
                    dutyQueryService);
        }

        @Test
        @DisplayName("A verdict with a refused reason reads, locks and saves nothing")
        void refusedReason_readsNothing() {
            // Arrange: the reason is refused.
            doThrow(new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VERDICT_REASON_INVALID))
                    .when(dutyActionVerdictValidator).ensureReasonStorable(proposalId, REASON_WITH_SPACES);

            // Act and Assert: the reviewer gets the refusal, and nothing was touched.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_021");
            verifyNoInteractions(dutyActionProposalRepository, dutyActionVerdictRepository, agentRunQueryService,
                    dutyQueryService);
        }

        @Test
        @DisplayName("An action that is not found has no run read and no duty locked")
        void missingProposal_readsNoRunAndLocksNothing() {
            // Arrange: the organization of the reviewer has no such action.
            when(dutyActionVerdictValidator.ensureProposalFound(Optional.empty(), proposalId))
                    .thenThrow(new NotFoundException(ExceptionDomainKayaError.NOT_DUTY_ACTION_PROPOSAL_FOUND));

            // Act and Assert: the reviewer gets the refusal.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_026");
            verifyNoInteractions(agentRunQueryService, dutyQueryService, dutyActionVerdictRepository);
        }

        @Test
        @DisplayName("A missing run is refused before the reviewer is compared with its agent")
        void missingRun_isRefusedBeforeTheAgentCheck() {
            // Arrange: the run of the action is gone.
            aProposalThatIsFound();
            when(agentRunQueryService.getRunOfOrganization(proposal.getOrganizationId(), proposal.getRunId()))
                    .thenThrow(new NotFoundException(ExceptionDomainKayaError.AGW_RUN_NOT_FOUND));

            // Act and Assert: the reviewer gets the refusal, and no duty was locked.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_AGW_012");
            verify(dutyActionVerdictValidator, never()).ensureReviewerIsNotAgentOfRun(any(), any(), any());
            verifyNoInteractions(dutyQueryService, dutyActionVerdictRepository);
        }

        @Test
        @DisplayName("The agent of the run is refused before the duty is locked")
        void agentOfTheRun_locksNothing() {
            // Arrange: the reviewer proposed the action.
            aProposalAndItsRun();
            doThrow(new ForbiddenException(ExceptionDomainKayaError.SEC_DUTY_ACTION_VERDICT_OWN_PROPOSAL))
                    .when(dutyActionVerdictValidator).ensureReviewerIsNotAgentOfRun(reviewer.getId(),
                            proposingRun.getAgentUserId(), proposalId);

            // Act and Assert: the reviewer gets the refusal.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(ForbiddenException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_022");
            verifyNoInteractions(dutyQueryService, dutyActionVerdictRepository);
        }

        @Test
        @DisplayName("The agent of the duty stores no verdict")
        void agentOfTheDuty_savesNothing() {
            // Arrange: the duty belongs to the reviewer now.
            aProposalOfALockedDuty();
            doThrow(new ForbiddenException(ExceptionDomainKayaError.SEC_DUTY_ACTION_VERDICT_OWN_PROPOSAL))
                    .when(dutyActionVerdictValidator).ensureReviewerIsNotAgentOfDuty(reviewer.getId(), duty,
                            proposalId);

            // Act and Assert: the reviewer gets the refusal, and nothing was saved.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(ForbiddenException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_022");
            verify(dutyActionVerdictRepository, never()).saveAndFlush(any(DutyActionVerdict.class));
        }

        @Test
        @DisplayName("An action of a duty that is not active stores no verdict")
        void inactiveDuty_savesNothing() {
            // Arrange: the duty does not act.
            aProposalOfALockedDuty();
            doThrow(new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_VERDICT_DUTY_NOT_ACTIVE))
                    .when(dutyActionVerdictValidator).ensureDutyActive(duty, proposalId);

            // Act and Assert: the reviewer gets the refusal, and nothing was saved.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_023");
            verify(dutyActionVerdictRepository, never()).saveAndFlush(any(DutyActionVerdict.class));
        }

        @Test
        @DisplayName("A duty that can not be locked reaches the check of the duty as missing")
        void missingDuty_isLeftToTheActiveDutyCheck() {
            // Arrange: the duty is gone, so neither the lock nor the read finds it.
            aProposalAndItsRun();
            when(dutyQueryService.lockDuty(proposal.getOrganizationId(), proposal.getDutyId())).thenReturn(false);
            when(dutyQueryService.findDuty(proposal.getOrganizationId(), proposal.getDutyId()))
                    .thenReturn(Optional.empty());
            doThrow(new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_VERDICT_DUTY_NOT_ACTIVE))
                    .when(dutyActionVerdictValidator).ensureDutyActive(Optional.empty(), proposalId);

            // Act and Assert: the reviewer gets the refusal, and nothing was saved.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_023");
            verify(dutyActionVerdictRepository, never()).saveAndFlush(any(DutyActionVerdict.class));
        }

        @Test
        @DisplayName("A judged action stores no second verdict")
        void judgedProposal_savesNothing() {
            // Arrange: the action already has a verdict.
            aProposalOfALockedDuty();
            when(dutyActionVerdictRepository.existsByProposalId(proposalId)).thenReturn(true);
            doThrow(new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_ALREADY_JUDGED))
                    .when(dutyActionVerdictValidator).ensureNotJudgedYet(proposalId, true);

            // Act and Assert: the reviewer gets the refusal, and nothing was saved.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_024");
            verify(dutyActionVerdictRepository, never()).saveAndFlush(any(DutyActionVerdict.class));
        }

        @Test
        @DisplayName("An action whose time for a verdict is over stores no verdict")
        void closedWindow_savesNothing() {
            // Arrange: the action has expired.
            aProposalOfALockedDuty();
            when(clock.instant()).thenReturn(NOW);
            doThrow(new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_EXPIRED))
                    .when(dutyActionVerdictValidator).ensureVerdictWindowOpen(proposal, NOW);

            // Act and Assert: the reviewer gets the refusal, and nothing was saved.
            assertThatThrownBy(() -> dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION,
                    REASON_WITH_SPACES))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_025");
            verify(dutyActionVerdictRepository, never()).saveAndFlush(any(DutyActionVerdict.class));
        }

        @Test
        @DisplayName("The reason of the verdict and the content of the proposal never reach a log line")
        void storedVerdict_staysOutOfTheLogs() {
            // Arrange: the action may be judged.
            anAllowedVerdict();

            // Act: the reviewer gives its verdict.
            dutyActionVerdictService.giveVerdict(reviewer, proposalId, DECISION, REASON_WITH_SPACES);

            // Assert
            // Something was logged, so the check below can not pass on an empty log.
            Collection<Invocation> logCalls = Mockito.mockingDetails(loggingService).getInvocations();
            assertThat(logCalls).isNotEmpty();
            // Nothing handed to the log holds a reason, the expectation, or a name or value of the action.
            for (Invocation logCall : logCalls) {
                assertThat(Arrays.deepToString(logCall.getArguments())).doesNotContain(VALUES.keySet())
                        .doesNotContain(VALUES.values()).doesNotContain(DutyActionVerdictFixture.REASON,
                                DutyActionProposalFixture.REASON, DutyActionProposalFixture.EXPECTATION);
            }
        }
    }
}
