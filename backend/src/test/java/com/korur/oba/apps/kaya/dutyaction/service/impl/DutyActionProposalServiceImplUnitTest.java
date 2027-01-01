package com.korur.oba.apps.kaya.dutyaction.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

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
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.dutyaction.dto.internal.DutyActionProposalInternal;
import com.korur.oba.apps.kaya.dutyaction.dto.request.DutyActionProposalRequest;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionVerdictRepository;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.util.DutyActionFingerprintUtil;
import com.korur.oba.apps.kaya.dutyaction.validator.DutyActionProposalValidator;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Proves that an action is stored for the duty of the locked run with its content unchanged, that every refusal stores
 * nothing, that a repeat is numbered after the latest attempt, and that the duty is locked before its proposals are
 * looked up and counted.
 *
 * Bigger picture:
 * The rules on the content and on the number of proposals have their own tests; this one covers how the service joins
 * them. That two proposals at the same moment really wait for each other can only be proven against PostgreSQL.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Proposing an action for a duty")
class DutyActionProposalServiceImplUnitTest {

    private static final DutyActionKind KIND = DutyActionKind.ADS_CAMPAIGN_PAUSE;
    private static final Map<String, String> VALUES = DutyActionProposalFixture.sampleValues();
    private static final String FINGERPRINT = DutyActionFingerprintUtil.fingerprint(KIND, VALUES);
    // Spaces and a line break around the text show that nothing is trimmed.
    private static final String REASON_WITH_SPACES = "  " + DutyActionProposalFixture.REASON + " \n";

    private final UUID runId = UUID.randomUUID();
    private final User agent = User.builder().id(UUID.randomUUID()).build();
    private final DutyActionProposalRequest request = new DutyActionProposalRequest(KIND.name(),
            new JsonMapper().valueToTree(VALUES), REASON_WITH_SPACES, DutyActionProposalFixture.EXPECTATION);

    // The running duty run of the agent, as the lock returns it.
    private final AgentRun lockedRun = AgentRun.builder().id(runId).organizationId(UUID.randomUUID())
            .dutyId(UUID.randomUUID()).build();
    // The proposal as the save returns it with its id.
    private final DutyActionProposal storedProposal = DutyActionProposal.builder().id(UUID.randomUUID())
            .dutyId(lockedRun.getDutyId()).runId(runId).actionValues(VALUES).reason(REASON_WITH_SPACES)
            .expectation(DutyActionProposalFixture.EXPECTATION).build();

    @Mock
    private DutyActionProposalRepository dutyActionProposalRepository;
    @Mock
    private DutyActionVerdictRepository dutyActionVerdictRepository;
    @Mock
    private DutyActionProposalValidator dutyActionProposalValidator;
    @Mock
    private Clock clock;
    @Mock
    private AgentRunQueryService agentRunQueryService;
    // Takes the log lines; the tests only check that no content is in them.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyActionProposalServiceImpl dutyActionProposalService;

    // The kind is on the list and the run can be locked.
    private void aRunThatMayPropose() {
        when(dutyActionProposalValidator.ensureKindOnTheList(runId, KIND.name())).thenReturn(KIND);
        when(agentRunQueryService.lockRunningDutyRun(agent, runId)).thenReturn(lockedRun);
    }

    // The run may propose, has 19 proposals, and the new one can be saved.
    private void aRunWithRoomForOneProposal() {
        aRunThatMayPropose();
        when(dutyActionProposalRepository.countByRunId(runId)).thenReturn(19L);
        when(dutyActionProposalRepository.saveAndFlush(any(DutyActionProposal.class))).thenReturn(storedProposal);
    }

    @Nested
    @DisplayName("Proposing an action for the agent's duty")
    class ProposeAction {

        @Test
        @DisplayName("The proposal belongs to the organization, duty and run of the locked run and keeps its content")
        void allowedProposal_isStoredForTheLockedRunWithUnchangedContent() {
            // Arrange: the run may propose an action.
            aRunWithRoomForOneProposal();

            // Act: the agent proposes the action.
            DutyActionProposal proposedAction = dutyActionProposalService.proposeAction(agent, runId, request);

            // Assert
            // The saved proposal has the ids of the locked run, the content the agent wrote and its fingerprint.
            ArgumentCaptor<DutyActionProposal> newProposal = ArgumentCaptor.forClass(DutyActionProposal.class);
            verify(dutyActionProposalRepository).saveAndFlush(newProposal.capture());
            assertThat(newProposal.getValue()).usingRecursiveComparison().isEqualTo(DutyActionProposal.builder()
                    .organizationId(lockedRun.getOrganizationId()).dutyId(lockedRun.getDutyId()).runId(runId)
                    .kind(KIND).actionValues(VALUES).reason(REASON_WITH_SPACES)
                    .expectation(DutyActionProposalFixture.EXPECTATION).fingerprint(FINGERPRINT).attempt(1).build());
            // A new action has no attempt that could have a verdict.
            verifyNoInteractions(dutyActionVerdictRepository);
            // The caller gets the proposal as it was stored, with its id.
            assertThat(proposedAction).isSameAs(storedProposal);
        }

        @Test
        @DisplayName("A repeat follows the latest attempt, whose verdict and the current time decide if it may")
        void repeatedAction_isStoredAsTheNextAttempt() {
            // Arrange
            // The run may propose, and the duty already tried the action twice.
            aRunWithRoomForOneProposal();
            Optional<DutyActionProposal> latestAttempt = Optional.of(DutyActionProposal.builder()
                    .id(UUID.randomUUID()).attempt(2).build());
            when(dutyActionProposalRepository.findFirstByDutyIdAndFingerprintOrderByAttemptDesc(
                    lockedRun.getDutyId(), FINGERPRINT)).thenReturn(latestAttempt);
            // The latest attempt has a verdict, and the clock shows a known time.
            Optional<DutyActionVerdict> latestVerdict = Optional.of(DutyActionVerdict.builder().build());
            when(dutyActionVerdictRepository.findByProposalId(latestAttempt.orElseThrow().getId()))
                    .thenReturn(latestVerdict);
            Instant now = Instant.parse("2026-12-20T08:15:30Z");
            when(clock.instant()).thenReturn(now);

            // Act: the agent proposes the action again.
            dutyActionProposalService.proposeAction(agent, runId, request);

            // Assert
            // The attempt, its verdict and the time are what the check decides on.
            verify(dutyActionProposalValidator).ensureProposableAgain(runId, lockedRun.getDutyId(), latestAttempt,
                    latestVerdict, now);
            // The saved proposal is the third attempt.
            ArgumentCaptor<DutyActionProposal> newProposal = ArgumentCaptor.forClass(DutyActionProposal.class);
            verify(dutyActionProposalRepository).saveAndFlush(newProposal.capture());
            assertThat(newProposal.getValue().getAttempt()).isEqualTo(3);
        }

        @Test
        @DisplayName("Content and rules of the kind are checked before the lock, and lookup and count come after it")
        void allowedProposal_isLookedUpAndCountedOnlyAfterTheLock() {
            // Arrange
            // The run may propose an action that the duty tried before.
            aRunWithRoomForOneProposal();
            Optional<DutyActionProposal> latestAttempt = Optional.of(DutyActionProposal.builder()
                    .id(UUID.randomUUID()).attempt(1).build());
            when(dutyActionProposalRepository.findFirstByDutyIdAndFingerprintOrderByAttemptDesc(
                    lockedRun.getDutyId(), FINGERPRINT)).thenReturn(latestAttempt);

            // Act: the agent proposes the action.
            dutyActionProposalService.proposeAction(agent, runId, request);

            // Assert: content, rules of the kind, lock, attempt, verdict, time, repeat, room and save, in this order.
            InOrder order = inOrder(dutyActionProposalValidator, agentRunQueryService, dutyActionProposalRepository,
                    dutyActionVerdictRepository, clock);
            order.verify(dutyActionProposalValidator).ensureKindOnTheList(runId, KIND.name());
            order.verify(dutyActionProposalValidator).ensureValuesAreTexts(runId, request.values());
            order.verify(dutyActionProposalValidator).ensureContentStorable(runId, new DutyActionProposalInternal(
                    KIND.name(), VALUES, REASON_WITH_SPACES, DutyActionProposalFixture.EXPECTATION));
            order.verify(dutyActionProposalValidator).ensureRulesOfKindKept(runId, KIND, VALUES);
            order.verify(agentRunQueryService).lockRunningDutyRun(agent, runId);
            order.verify(dutyActionProposalRepository).findFirstByDutyIdAndFingerprintOrderByAttemptDesc(
                    lockedRun.getDutyId(), FINGERPRINT);
            order.verify(dutyActionVerdictRepository).findByProposalId(latestAttempt.orElseThrow().getId());
            order.verify(clock).instant();
            order.verify(dutyActionProposalValidator).ensureProposableAgain(runId, lockedRun.getDutyId(),
                    latestAttempt, Optional.empty(), null);
            order.verify(dutyActionProposalRepository).countByRunId(runId);
            order.verify(dutyActionProposalValidator).ensureRunHasRoomForProposal(runId, 19L);
            order.verify(dutyActionProposalRepository).saveAndFlush(any(DutyActionProposal.class));
        }

        @Test
        @DisplayName("A kind that is not on the list locks nothing and stores nothing")
        void refusedKind_locksAndStoresNothing() {
            // Arrange: the kind is not on the list.
            when(dutyActionProposalValidator.ensureKindOnTheList(runId, KIND.name()))
                    .thenThrow(new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_KIND_UNKNOWN));

            // Act and Assert: the agent gets the refusal, and neither the run nor the proposals were touched.
            assertThatThrownBy(() -> dutyActionProposalService.proposeAction(agent, runId, request))
                    .isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_013");
            verifyNoInteractions(agentRunQueryService, dutyActionProposalRepository);
        }

        @Test
        @DisplayName("Values that are not all texts lock nothing and store nothing")
        void refusedValues_lockAndStoreNothing() {
            // Arrange: the values are refused.
            doThrow(new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUES_INVALID))
                    .when(dutyActionProposalValidator).ensureValuesAreTexts(runId, request.values());

            // Act and Assert: the agent gets the refusal, and neither the run nor the proposals were touched.
            assertThatThrownBy(() -> dutyActionProposalService.proposeAction(agent, runId, request))
                    .isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_014");
            verifyNoInteractions(agentRunQueryService, dutyActionProposalRepository);
        }

        @Test
        @DisplayName("Values that break a rule of their kind lock nothing and store nothing")
        void brokenRuleOfTheKind_locksAndStoresNothing() {
            // Arrange: the kind is on the list, but the values do not have the names that it takes.
            when(dutyActionProposalValidator.ensureKindOnTheList(runId, KIND.name())).thenReturn(KIND);
            doThrow(new ValidationException(ExceptionDomainKayaError.VAL_DUTY_ACTION_VALUE_NAMES_WRONG))
                    .when(dutyActionProposalValidator).ensureRulesOfKindKept(runId, KIND, VALUES);

            // Act and Assert: the agent gets the refusal, and neither the run nor the proposals were touched.
            assertThatThrownBy(() -> dutyActionProposalService.proposeAction(agent, runId, request))
                    .isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_019");
            verifyNoInteractions(agentRunQueryService, dutyActionProposalRepository);
        }

        @Test
        @DisplayName("A run that may not write for its duty stores nothing")
        void refusedRun_storesNothing() {
            // Arrange: the run has already ended.
            when(agentRunQueryService.lockRunningDutyRun(agent, runId))
                    .thenThrow(new ConflictException(ExceptionDomainKayaError.AGW_RUN_NOT_RUNNING));

            // Act and Assert: the agent gets the refusal, and the proposals were not touched.
            assertThatThrownBy(() -> dutyActionProposalService.proposeAction(agent, runId, request))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_AGW_019");
            verifyNoInteractions(dutyActionProposalRepository);
        }

        @Test
        @DisplayName("A refused repeat is answered before the proposals of the run are counted")
        void refusedRepeat_countsAndStoresNothing() {
            // Arrange: the check refuses to propose the action again.
            aRunThatMayPropose();
            doThrow(new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_ALREADY_PROPOSED))
                    .when(dutyActionProposalValidator).ensureProposableAgain(runId, lockedRun.getDutyId(),
                            Optional.empty(), Optional.empty(), null);

            // Act and Assert: the agent learns of the repeat, and nothing was counted or saved.
            assertThatThrownBy(() -> dutyActionProposalService.proposeAction(agent, runId, request))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_017");
            verify(dutyActionProposalRepository, never()).countByRunId(any());
            verify(dutyActionProposalRepository, never()).saveAndFlush(any(DutyActionProposal.class));
        }

        @Test
        @DisplayName("A run that already proposed 20 actions stores no other one")
        void fullRun_storesNothing() {
            // Arrange: the run has 20 proposals, so it has no room.
            aRunThatMayPropose();
            when(dutyActionProposalRepository.countByRunId(runId)).thenReturn(20L);
            doThrow(new ConflictException(ExceptionDomainKayaError.STA_DUTY_ACTION_RUN_FULL))
                    .when(dutyActionProposalValidator).ensureRunHasRoomForProposal(runId, 20L);

            // Act and Assert: the agent learns that its run is full, and nothing was saved.
            assertThatThrownBy(() -> dutyActionProposalService.proposeAction(agent, runId, request))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_018");
            verify(dutyActionProposalRepository, never()).saveAndFlush(any(DutyActionProposal.class));
        }

        @Test
        @DisplayName("The content of a stored proposal never reaches a log line")
        void storedProposal_staysOutOfTheLogs() {
            // Arrange: the run may propose an action.
            aRunWithRoomForOneProposal();

            // Act: the agent proposes the action.
            dutyActionProposalService.proposeAction(agent, runId, request);

            // Assert
            // Something was logged, so the check below can not pass on an empty log.
            Collection<Invocation> logCalls = Mockito.mockingDetails(loggingService).getInvocations();
            assertThat(logCalls).isNotEmpty();
            // Nothing handed to the log holds a name, a value, the reason or the expectation.
            for (Invocation logCall : logCalls) {
                assertThat(Arrays.deepToString(logCall.getArguments())).doesNotContain(VALUES.keySet())
                        .doesNotContain(VALUES.values()).doesNotContain(DutyActionProposalFixture.REASON,
                                DutyActionProposalFixture.EXPECTATION);
            }
        }
    }
}
