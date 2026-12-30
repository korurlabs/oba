package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.duty.service.DutyService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Proves when the run of the day of a duty is queued, and that a duty that is held back keeps its day.
 *
 * Bigger picture:
 * Every test begins with a duty that may start: it is due, its organization is active, it has no open run, a run of the
 * day is left, its agent has an owner and its day is not settled. A test then changes the one thing it is about.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
class AgentDutyRunServiceImplUnitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private DutyQueryService dutyQueryService;
    @Mock
    private DutyService dutyService;
    @Mock
    private OrganizationQueryService organizationQueryService;
    @Mock
    private AgentRoutineService agentRoutineService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private Clock clock;
    @Mock
    private LoggingService loggingService;

    private AgentDutyRunServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();
    private final UUID agentUserId = UUID.randomUUID();
    private final UUID ownerUserId = UUID.randomUUID();
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-29T12:00:00Z"));
    private final Duty duty = Duty.builder().id(dutyId).organizationId(organizationId).agentUserId(agentUserId)
            .status(DutyStatus.ACTIVE).startTime(LocalTime.of(6, 30)).dueFrom(TODAY.minusDays(1)).maxRunsPerDay(1)
            .build();

    @BeforeEach
    void setUpDutyThatMayStart() {
        service = new AgentDutyRunServiceImpl(agentRunRepository,
                new AgentRunValidator(agentRunRepository, loggingService), dutyQueryService, dutyService,
                organizationQueryService, agentRoutineService, applicationEventPublisher, clock, loggingService);
        lenient().when(clock.instant()).thenAnswer((InvocationOnMock call) -> now.get());
        lenient().when(dutyQueryService.lockDuty(organizationId, dutyId)).thenReturn(true);
        lenient().when(dutyQueryService.findDuty(organizationId, dutyId)).thenReturn(Optional.of(duty));
        lenient().when(organizationQueryService.findOrganizationStatus(organizationId))
                .thenReturn(Optional.of(OrganizationStatus.ACTIVE));
        lenient().when(agentRoutineService.findFiringOwner(organizationId, agentUserId))
                .thenReturn(Optional.of(ownerUserId));
        lenient().when(dutyService.settleRunDay(organizationId, dutyId, TODAY)).thenReturn(true);
        lenient().when(agentRunRepository.saveAndFlush(any(AgentRun.class)))
                .thenAnswer((InvocationOnMock call) -> call.getArgument(0));
    }

    @Nested
    @DisplayName("Queueing the daily run of a duty")
    class QueueDailyRun {

        @Test
        @DisplayName("A due duty is locked and read, then its day is settled, its run stored and the fire asked for")
        void dueDuty_locksThenReadsThenSettlesThenStores() {
            // Arrange: the duty may start.
            ArgumentCaptor<AgentRun> storedRun = ArgumentCaptor.forClass(AgentRun.class);

            // Act: queue its run of the day.
            boolean queued = service.queueDailyRun(organizationId, dutyId);

            // Assert: the steps happen in the order that keeps two servers apart.
            assertThat(queued).isTrue();
            InOrder order = inOrder(dutyQueryService, clock, dutyService, agentRunRepository,
                    applicationEventPublisher);
            order.verify(dutyQueryService).lockDuty(organizationId, dutyId);
            order.verify(dutyQueryService).findDuty(organizationId, dutyId);
            order.verify(clock).instant();
            order.verify(dutyService).settleRunDay(organizationId, dutyId, TODAY);
            order.verify(agentRunRepository).saveAndFlush(storedRun.capture());
            order.verify(applicationEventPublisher)
                    .publishEvent(new AgentRunFireRequestedEvent(organizationId, agentUserId));
            // The run is a queued duty run of the agent for its owner, without a ticket or a plan.
            AgentRun run = storedRun.getValue();
            assertThat(run.getOrganizationId()).isEqualTo(organizationId);
            assertThat(run.getDutyId()).isEqualTo(dutyId);
            assertThat(run.getAgentUserId()).isEqualTo(agentUserId);
            assertThat(run.getAgentOwnerUserId()).isEqualTo(ownerUserId);
            assertThat(run.getKind()).isEqualTo(AgentRunKind.DUTY);
            assertThat(run.getState()).isEqualTo(AgentRunState.QUEUED);
            assertThat(run.getTicketId()).isNull();
            assertThat(run.getPlanId()).isNull();
        }

        @Test
        @DisplayName("A call that waited for the duty over midnight does not start the run of the day before")
        void lockGrantedAfterMidnight_doesNotStartYesterday() {
            // Arrange: a duty of 23:00 is asked for at 23:59, and its lock is granted after midnight.
            duty.setStartTime(LocalTime.of(23, 0));
            now.set(Instant.parse("2026-12-29T23:59:00Z"));
            when(dutyQueryService.lockDuty(organizationId, dutyId)).thenAnswer((InvocationOnMock call) -> {
                now.set(Instant.parse("2026-12-30T00:00:01Z"));
                return true;
            });

            // Act: queue its run of the day.
            boolean queued = service.queueDailyRun(organizationId, dutyId);

            // Assert: the new day's start time has not come, so nothing is queued.
            assertNothingQueued(queued);
        }

        @Test
        @DisplayName("The runs of the day are those since midnight in UTC")
        void runsOfTheDay_areCountedFromMidnightInUtc() {
            // Arrange: a moment that is already the next day east of UTC.
            now.set(Instant.parse("2026-12-29T22:30:00Z"));

            // Act: queue the run of the day.
            service.queueDailyRun(organizationId, dutyId);

            // Assert: the count starts at midnight of the UTC day.
            verify(agentRunRepository).countRunsOfDutySince(organizationId, dutyId,
                    Instant.parse("2026-12-29T00:00:00Z"));
        }

        @Test
        @DisplayName("A duty that is gone gets no run")
        void dutyGone_queuesNothing() {
            // Arrange: the organization has no such duty.
            when(dutyQueryService.lockDuty(organizationId, dutyId)).thenReturn(false);

            // Act: queue its run of the day.
            boolean queued = service.queueDailyRun(organizationId, dutyId);

            // Assert: nothing is queued, and the duty is not read without its lock.
            assertNothingQueued(queued);
            verify(dutyQueryService, never()).findDuty(organizationId, dutyId);
        }

        @ParameterizedTest
        @EnumSource(value = DutyStatus.class, names = {"STOPPED", "PAUSED"})
        @DisplayName("A duty that was stopped or paused after the list was read gets no run")
        void dutyStoppedAfterTheList_queuesNothing(DutyStatus status) {
            // Arrange: under its lock the duty is no longer active.
            duty.setStatus(status);

            // Act: queue its run of the day.
            boolean queued = service.queueDailyRun(organizationId, dutyId);

            // Assert: nothing is queued.
            assertNothingQueued(queued);
        }

        @Test
        @DisplayName("A duty of an organization that is not active gets no run")
        void organizationNotActive_queuesNothing() {
            // Arrange: the organization is disabled.
            when(organizationQueryService.findOrganizationStatus(organizationId))
                    .thenReturn(Optional.of(OrganizationStatus.DISABLED));

            // Act: queue the run of the day.
            boolean queued = service.queueDailyRun(organizationId, dutyId);

            // Assert: nothing is queued.
            assertNothingQueued(queued);
        }

        @Test
        @DisplayName("A duty with an open run gets no other one")
        void openRun_queuesNothing() {
            // Arrange: a run of the duty is still open.
            when(agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(organizationId, dutyId,
                    AgentRunConstant.OPEN_STATES)).thenReturn(List.of(AgentRun.builder().build()));

            // Act: queue the run of the day.
            boolean queued = service.queueDailyRun(organizationId, dutyId);

            // Assert: nothing is queued.
            assertNothingQueued(queued);
        }

        @Test
        @DisplayName("A duty that used its runs of the day gets no run")
        void noRunLeft_queuesNothing() {
            // Arrange: the one run of the day is used.
            when(agentRunRepository.countRunsOfDutySince(organizationId, dutyId,
                    Instant.parse("2026-12-29T00:00:00Z"))).thenReturn(1L);

            // Act: queue the run of the day.
            boolean queued = service.queueDailyRun(organizationId, dutyId);

            // Assert: nothing is queued.
            assertNothingQueued(queued);
        }

        @Test
        @DisplayName("A duty whose agent can not be started keeps its day")
        void agentNotStartable_queuesNothing() {
            // Arrange: the agent has nobody to run for.
            when(agentRoutineService.findFiringOwner(organizationId, agentUserId)).thenReturn(Optional.empty());

            // Act: queue the run of the day.
            boolean queued = service.queueDailyRun(organizationId, dutyId);

            // Assert: nothing is queued.
            assertNothingQueued(queued);
        }

        @Test
        @DisplayName("A day that was settled before gets no second run")
        void dayAlreadySettled_queuesNothing() {
            // Arrange: the day can not be settled again.
            when(dutyService.settleRunDay(organizationId, dutyId, TODAY)).thenReturn(false);

            // Act: queue the run of the day.
            boolean queued = service.queueDailyRun(organizationId, dutyId);

            // Assert: no run is stored and no fire is asked for.
            assertThat(queued).isFalse();
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A run that can not be stored fails the call and fires no agent")
        void runNotStored_failureReachesTheCallerAndNothingFires() {
            // Arrange: the database refuses the run.
            DataIntegrityViolationException refusal = new DataIntegrityViolationException("refused");
            when(agentRunRepository.saveAndFlush(any(AgentRun.class))).thenThrow(refusal);

            // Act and Assert: the failure reaches the caller, whose rollback frees the day.
            assertThatThrownBy(() -> service.queueDailyRun(organizationId, dutyId)).isSameAs(refusal);
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    // The call queued nothing: no day is settled, no run is stored and no fire is asked for.
    private void assertNothingQueued(boolean queued) {
        assertThat(queued).isFalse();
        verifyNoInteractions(dutyService, applicationEventPublisher);
        verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
    }
}
