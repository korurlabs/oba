package com.korur.oba.apps.skills.agentwork.service.impl;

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
import org.springframework.dao.QueryTimeoutException;
import org.springframework.test.util.ReflectionTestUtils;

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
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.skills.agentwork.helper.AgentDutyRunNoticeRequester;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.apps.skills.duty.service.DutyService;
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
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Proves when the run of the day of a duty is queued, that a duty that is held back keeps its day, and when the named
 * person is told that an ended day had no run.
 *
 * Bigger picture:
 * Every test begins with a duty that may start: it is due, its organization is active, it has no open run, a run of the
 * day is left, its agent has an owner and its day is not settled. A test then changes the one thing it is about. The
 * tests of the ended day begin with a duty that was due yesterday, was checked the day before and had no run.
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
    private AgentDutyRunNoticeRequester agentDutyRunNoticeRequester;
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
                new AgentRunValidator(agentRunRepository, loggingService), agentDutyRunNoticeRequester,
                dutyQueryService, dutyService, organizationQueryService, agentRoutineService, applicationEventPublisher, clock, loggingService);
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

    @Nested
    @DisplayName("Checking the ended day of a duty")
    class CheckEndedDay {

        private final LocalDate yesterday = TODAY.minusDays(1);

        @BeforeEach
        void setUpDayWithoutRun() {
            ReflectionTestUtils.setField(duty, "lastCheckedDay", TODAY.minusDays(2));
            lenient().when(dutyService.settleCheckedDay(organizationId, dutyId, yesterday)).thenReturn(true);
        }

        @Test
        @DisplayName("A day without a run is settled under the lock of the duty, and then the notice is asked for")
        void dayWithoutRun_locksThenReadsThenSettlesThenAsksForTheNotice() {
            // Arrange: the duty had no run yesterday.

            // Act: check its ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: the steps happen in the order that keeps two servers apart.
            assertThat(noticeRequested).isTrue();
            InOrder order = inOrder(dutyQueryService, clock, dutyService, agentDutyRunNoticeRequester);
            order.verify(dutyQueryService).lockDuty(organizationId, dutyId);
            order.verify(dutyQueryService).findDuty(organizationId, dutyId);
            order.verify(clock).instant();
            order.verify(dutyService).settleCheckedDay(organizationId, dutyId, yesterday);
            order.verify(agentDutyRunNoticeRequester).requestNoticeOfDayWithoutRun(duty, yesterday);
            // The runs counted are those of exactly the ended UTC day.
            verify(agentRunRepository).countRunsOfDutyBetween(organizationId, dutyId,
                    Instant.parse("2026-12-28T00:00:00Z"), Instant.parse("2026-12-29T00:00:00Z"));
        }

        @Test
        @DisplayName("A day with a run is settled and nobody is told")
        void dayWithRun_settlesAndTellsNobody() {
            // Arrange: one run was made yesterday.
            when(agentRunRepository.countRunsOfDutyBetween(organizationId, dutyId,
                    Instant.parse("2026-12-28T00:00:00Z"), Instant.parse("2026-12-29T00:00:00Z"))).thenReturn(1L);

            // Act: check the ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: the day is used up without a notice.
            assertSettledAndNobodyTold(noticeRequested, yesterday);
        }

        @Test
        @DisplayName("A run of the day that was stored after midnight still counts")
        void runStoredAfterMidnight_tellsNobody() {
            // Arrange: the last run day is yesterday, although the count of that day finds nothing.
            ReflectionTestUtils.setField(duty, "lastRunDay", yesterday);

            // Act: check the ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: nobody is told.
            assertSettledAndNobodyTold(noticeRequested, yesterday);
        }

        @Test
        @DisplayName("A duty that is gone has no day to check")
        void dutyGone_settlesNothing() {
            // Arrange: the organization has no such duty.
            when(dutyQueryService.lockDuty(organizationId, dutyId)).thenReturn(false);

            // Act: check its ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: nothing is settled or told.
            assertNothingSettled(noticeRequested);
        }

        @ParameterizedTest
        @EnumSource(value = DutyStatus.class, names = {"STOPPED", "PAUSED"})
        @DisplayName("A stopped or paused duty keeps its checked day")
        void stoppedOrPausedDuty_settlesNothing(DutyStatus status) {
            // Arrange: under its lock the duty is not at work.
            duty.setStatus(status);

            // Act: check its ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: nothing is settled or told.
            assertNothingSettled(noticeRequested);
        }

        @Test
        @DisplayName("A duty whose first due day has not come has no day to check")
        void dutyNotYetDue_settlesNothing() {
            // Arrange: the duty is due from tomorrow.
            duty.setDueFrom(TODAY.plusDays(1));

            // Act: check its ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: nothing is settled or told.
            assertNothingSettled(noticeRequested);
        }

        @Test
        @DisplayName("A day that was checked before is not checked again")
        void dayAlreadyChecked_settlesNothing() {
            // Arrange: yesterday is checked.
            ReflectionTestUtils.setField(duty, "lastCheckedDay", yesterday);

            // Act: check the ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: nothing is settled or told.
            assertNothingSettled(noticeRequested);
        }

        @Test
        @DisplayName("A day that another call settled is not told a second time")
        void settledByAnotherCall_tellsNobody() {
            // Arrange: the day can not be settled again.
            when(dutyService.settleCheckedDay(organizationId, dutyId, yesterday)).thenReturn(false);

            // Act: check the ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: nobody is told.
            assertThat(noticeRequested).isFalse();
            verifyNoInteractions(agentDutyRunNoticeRequester);
        }

        @Test
        @DisplayName("A first look before the start time settles yesterday, so today is still watched")
        void firstLookBeforeTheStartTime_settlesYesterdayAndTellsNobody() {
            // Arrange: a duty that was never checked, one hour and a half before its start time.
            ReflectionTestUtils.setField(duty, "lastCheckedDay", null);
            now.set(Instant.parse("2026-12-29T05:00:00Z"));

            // Act: check its ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: yesterday is used up without a notice.
            assertSettledAndNobodyTold(noticeRequested, yesterday);
        }

        @Test
        @DisplayName("A first look in the minute of the start time still counts as not after it")
        void firstLookInTheMinuteOfTheStartTime_settlesYesterday() {
            // Arrange: a duty that was never checked, a moment after its start time of 06:30.
            ReflectionTestUtils.setField(duty, "lastCheckedDay", null);
            now.set(Instant.parse("2026-12-29T06:30:00.500Z"));

            // Act: check its ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: yesterday is settled, not today.
            assertSettledAndNobodyTold(noticeRequested, yesterday);
        }

        @Test
        @DisplayName("A first look after the start time settles today, which nobody watched")
        void firstLookAfterTheStartTime_settlesTodayAndTellsNobody() {
            // Arrange: a duty that was never checked, looked at long after its start time.
            ReflectionTestUtils.setField(duty, "lastCheckedDay", null);
            when(dutyService.settleCheckedDay(organizationId, dutyId, TODAY)).thenReturn(true);

            // Act: check its ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: today is used up without a notice.
            assertSettledAndNobodyTold(noticeRequested, TODAY);
        }

        @Test
        @DisplayName("A day before the first due day of a restarted duty is settled without a notice")
        void dayBeforeTheFirstDueDay_settlesAndTellsNobody() {
            // Arrange: a duty that is due again from today and still holds an old checked day.
            duty.setDueFrom(TODAY);
            ReflectionTestUtils.setField(duty, "lastCheckedDay", TODAY.minusDays(10));

            // Act: check its ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: nobody hears about the time it was stopped.
            assertSettledAndNobodyTold(noticeRequested, yesterday);
        }

        @Test
        @DisplayName("The day of an organization that is not active is settled without a notice")
        void organizationNotActive_settlesAndTellsNobody() {
            // Arrange: the organization is disabled.
            when(organizationQueryService.findOrganizationStatus(organizationId))
                    .thenReturn(Optional.of(OrganizationStatus.DISABLED));

            // Act: check the ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: the day is used up without a notice.
            assertSettledAndNobodyTold(noticeRequested, yesterday);
        }

        @Test
        @DisplayName("After several days without a check only the last ended day is told")
        void severalDaysMissed_tellsOnlyTheLastOne() {
            // Arrange: the duty was last checked five days ago.
            duty.setDueFrom(TODAY.minusDays(10));
            ReflectionTestUtils.setField(duty, "lastCheckedDay", TODAY.minusDays(5));

            // Act: check the ended day.
            service.checkEndedDay(organizationId, dutyId);

            // Assert: yesterday is the one day settled and told.
            verify(dutyService).settleCheckedDay(organizationId, dutyId, yesterday);
            verify(agentDutyRunNoticeRequester).requestNoticeOfDayWithoutRun(duty, yesterday);
            verifyNoMoreInteractions(dutyService, agentDutyRunNoticeRequester);
        }

        @Test
        @DisplayName("A call that waited for the duty over midnight checks the day that ended by then")
        void lockGrantedAfterMidnight_checksTheDayThatEndedByThen() {
            // Arrange: the check starts before midnight, and the lock is granted after it.
            now.set(Instant.parse("2026-12-29T23:59:00Z"));
            when(dutyQueryService.lockDuty(organizationId, dutyId)).thenAnswer((InvocationOnMock call) -> {
                now.set(Instant.parse("2026-12-30T00:00:01Z"));
                return true;
            });
            when(dutyService.settleCheckedDay(organizationId, dutyId, TODAY)).thenReturn(true);

            // Act: check the ended day.
            boolean noticeRequested = service.checkEndedDay(organizationId, dutyId);

            // Assert: the day that has just ended is told.
            assertThat(noticeRequested).isTrue();
            verify(agentDutyRunNoticeRequester).requestNoticeOfDayWithoutRun(duty, TODAY);
        }

        @Test
        @DisplayName("A day that can not be settled fails the call and nobody is told")
        void settleFails_failureReachesTheCallerAndNobodyIsTold() {
            // Arrange: the database does not answer.
            QueryTimeoutException timeout = new QueryTimeoutException("timeout");
            when(dutyService.settleCheckedDay(organizationId, dutyId, yesterday)).thenThrow(timeout);

            // Act and Assert: the failure reaches the caller, and no notice is asked for.
            assertThatThrownBy(() -> service.checkEndedDay(organizationId, dutyId)).isSameAs(timeout);
            verifyNoInteractions(agentDutyRunNoticeRequester);
        }

        // The call used up that day and asked for no notice.
        private void assertSettledAndNobodyTold(boolean noticeRequested, LocalDate settledDay) {
            assertThat(noticeRequested).isFalse();
            verify(dutyService).settleCheckedDay(organizationId, dutyId, settledDay);
            verifyNoInteractions(agentDutyRunNoticeRequester);
        }

        // The call left the duty as it was and asked for no notice.
        private void assertNothingSettled(boolean noticeRequested) {
            assertThat(noticeRequested).isFalse();
            verifyNoInteractions(dutyService, agentDutyRunNoticeRequester);
        }
    }

    // The call queued nothing: no day is settled, no run is stored and no fire is asked for.
    private void assertNothingQueued(boolean queued) {
        assertThat(queued).isFalse();
        verifyNoInteractions(dutyService, applicationEventPublisher);
        verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
    }
}
