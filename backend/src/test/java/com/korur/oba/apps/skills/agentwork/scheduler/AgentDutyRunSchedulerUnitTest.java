package com.korur.oba.apps.skills.agentwork.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

// 2. Third-party

// 3. Java SDK
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentDutyRunService;
import com.korur.oba.apps.skills.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.apps.skills.duty.service.DutyService;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Proves which duties the job asks a daily run for and a check of the ended day, when it clears the checked days, and
 * that one failure stops no other duty.
 *
 * Bigger picture:
 * Each run spends a session of a person, so a job that is turned off must do nothing, and a duty that is not due must
 * not be asked for a run. The job runs every minute, so a duty that is due just before midnight is still seen. The
 * checked days are cleared only while the job is turned off, because the check needs them to tell no day twice.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
class AgentDutyRunSchedulerUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    @Mock
    private DutyQueryService dutyQueryService;
    @Mock
    private DutyService dutyService;
    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentDutyRunService agentDutyRunService;
    @Mock
    private Clock clock;
    @Mock
    private LoggingService loggingService;

    private final AgentRunProperties properties = new AgentRunProperties();

    private AgentDutyRunScheduler scheduler;

    @BeforeEach
    void setUp() {
        lenient().when(clock.instant()).thenReturn(NOW);
        properties.setDailyDutyRunsEnabled(true);
        scheduler = new AgentDutyRunScheduler(properties, dutyQueryService, dutyService,
                new AgentRunValidator(agentRunRepository, loggingService), agentDutyRunService, clock, loggingService);
    }

    @Nested
    @DisplayName("Queueing the daily runs of the due duties")
    class QueueDueRuns {

        @Test
        @DisplayName("A job that is turned off reads nothing and starts nothing")
        void settingOff_readsNothing() {
            // Arrange: the daily duty runs are turned off.
            properties.setDailyDutyRunsEnabled(false);

            // Act: the job runs.
            scheduler.queueDueRuns();

            // Assert: neither the clock nor the database is used, and no run is asked for.
            verifyNoInteractions(clock, dutyQueryService, dutyService, agentRunRepository, agentDutyRunService);
        }

        @Test
        @DisplayName("Each due duty is asked for once, in its own organization")
        void dueDuties_areEachAskedOnce() {
            // Arrange: two due duties of two organizations.
            Duty first = aDueDuty().build();
            Duty second = aDueDuty().build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(first, second));

            // Act: the job runs.
            scheduler.queueDueRuns();

            // Assert: each duty is asked for once and nothing else is.
            verify(agentDutyRunService).queueDailyRun(first.getOrganizationId(), first.getId());
            verify(agentDutyRunService).queueDailyRun(second.getOrganizationId(), second.getId());
            verifyNoMoreInteractions(agentDutyRunService);
        }

        @Test
        @DisplayName("A duty whose day is already settled is not asked again")
        void settledDuty_isNotAsked() {
            // Arrange: a listed duty that had its run today.
            Duty settled = aDueDuty().lastRunDay(TODAY).build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(settled));

            // Act: the job runs.
            scheduler.queueDueRuns();

            // Assert: no run is asked for.
            verifyNoInteractions(agentDutyRunService);
        }

        @Test
        @DisplayName("A duty is not asked before its start time")
        void startTimeNotReached_isNotAsked() {
            // Arrange: a duty that starts one minute from now.
            Duty later = aDueDuty().startTime(LocalTime.of(12, 1)).build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(later));

            // Act: the job runs.
            scheduler.queueDueRuns();

            // Assert: no run is asked for.
            verifyNoInteractions(agentDutyRunService);
        }

        @Test
        @DisplayName("A duty that fails stops no other duty")
        void oneDutyFails_theOthersAreStillAsked() {
            // Arrange: the run of the first of two due duties can not be stored.
            Duty failing = aDueDuty().build();
            Duty other = aDueDuty().build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(failing, other));
            when(agentDutyRunService.queueDailyRun(failing.getOrganizationId(), failing.getId()))
                    .thenThrow(new QueryTimeoutException("timeout"));
            when(agentDutyRunService.queueDailyRun(other.getOrganizationId(), other.getId())).thenReturn(true);

            // Act: the job runs.
            Throwable thrown = catchThrowable(scheduler::queueDueRuns);

            // Assert: the failure stays in the job, and the other duty is still asked.
            assertThat(thrown).isNull();
            verify(agentDutyRunService).queueDailyRun(other.getOrganizationId(), other.getId());
        }

        @Test
        @DisplayName("A list that can not be read starts nothing and fails only this run of the job")
        void listNotRead_asksForNoDutyAndDoesNotThrow() {
            // Arrange: the database does not answer.
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenThrow(new QueryTimeoutException("timeout"));

            // Act and Assert: the job ends normally.
            assertThatCode(scheduler::queueDueRuns).doesNotThrowAnyException();
            verifyNoInteractions(agentDutyRunService);
        }

        @Test
        @DisplayName("A duty whose ended day is unchecked is checked once, in its own organization")
        void uncheckedDuty_isCheckedOnce() {
            // Arrange: a listed duty that had its run today and was last checked two days ago.
            Duty unchecked = aDueDuty().lastRunDay(TODAY).lastCheckedDay(TODAY.minusDays(2)).build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(unchecked));

            // Act: the job runs.
            scheduler.queueDueRuns();

            // Assert: the ended day is checked once and nothing else is asked for.
            verify(agentDutyRunService).checkEndedDay(unchecked.getOrganizationId(), unchecked.getId());
            verifyNoMoreInteractions(agentDutyRunService);
        }

        @Test
        @DisplayName("A duty whose ended day is checked is not checked again")
        void checkedDuty_isNotChecked() {
            // Arrange: a listed duty that had its run today and whose yesterday is checked.
            Duty checked = aDueDuty().lastRunDay(TODAY).build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(checked));

            // Act: the job runs.
            scheduler.queueDueRuns();

            // Assert: no check is asked for.
            verifyNoInteractions(agentDutyRunService);
        }

        @Test
        @DisplayName("Every daily start of the minute comes before the checks of the ended days")
        void dailyStarts_comeBeforeTheChecks() {
            // Arrange: two due duties that are unchecked.
            Duty first = aDueDuty().lastCheckedDay(null).build();
            Duty second = aDueDuty().lastCheckedDay(null).build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(first, second));

            // Act: the job runs.
            scheduler.queueDueRuns();

            // Assert: both starts are asked for before the first check.
            InOrder order = inOrder(agentDutyRunService);
            order.verify(agentDutyRunService).queueDailyRun(first.getOrganizationId(), first.getId());
            order.verify(agentDutyRunService).queueDailyRun(second.getOrganizationId(), second.getId());
            order.verify(agentDutyRunService).checkEndedDay(first.getOrganizationId(), first.getId());
            order.verify(agentDutyRunService).checkEndedDay(second.getOrganizationId(), second.getId());
        }

        @Test
        @DisplayName("A check that fails stops no other check")
        void oneCheckFails_theOthersAreStillChecked() {
            // Arrange: the check of the first of two unchecked duties fails.
            Duty failing = aDueDuty().lastCheckedDay(null).build();
            Duty other = aDueDuty().lastCheckedDay(null).build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(failing, other));
            when(agentDutyRunService.checkEndedDay(failing.getOrganizationId(), failing.getId()))
                    .thenThrow(new QueryTimeoutException("timeout"));
            when(agentDutyRunService.checkEndedDay(other.getOrganizationId(), other.getId())).thenReturn(true);

            // Act: the job runs.
            Throwable thrown = catchThrowable(scheduler::queueDueRuns);

            // Assert: the failure stays in the job, and the other duty is still checked.
            assertThat(thrown).isNull();
            verify(agentDutyRunService).checkEndedDay(other.getOrganizationId(), other.getId());
        }

        @Test
        @DisplayName("A start that fails does not stop the check of the ended day")
        void startFails_theEndedDayIsStillChecked() {
            // Arrange: the run of an unchecked duty can not be stored.
            Duty failing = aDueDuty().lastCheckedDay(null).build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(failing));
            when(agentDutyRunService.queueDailyRun(failing.getOrganizationId(), failing.getId()))
                    .thenThrow(new QueryTimeoutException("timeout"));

            // Act: the job runs.
            scheduler.queueDueRuns();

            // Assert: the duty is still checked.
            verify(agentDutyRunService).checkEndedDay(failing.getOrganizationId(), failing.getId());
        }

        @Test
        @DisplayName("A duty is checked for its ended day also before its start time of today")
        void dutyBeforeItsStartTime_isStillChecked() {
            // Arrange: an unchecked duty that starts one minute from now.
            Duty later = aDueDuty().startTime(LocalTime.of(12, 1)).lastCheckedDay(null).build();
            when(dutyQueryService.listActiveDutiesDueBy(TODAY)).thenReturn(List.of(later));

            // Act: the job runs.
            scheduler.queueDueRuns();

            // Assert: the check is asked for and no run is.
            verify(agentDutyRunService).checkEndedDay(later.getOrganizationId(), later.getId());
            verifyNoMoreInteractions(agentDutyRunService);
        }

        @Test
        @DisplayName("The job runs every minute in UTC, up to the last minute of the day")
        void everyMinute_isTheSchedule() throws NoSuchMethodException {
            // Arrange: the schedule declared on the job, and a moment before 23:57 UTC.
            Scheduled scheduled = AgentDutyRunScheduler.class.getMethod("queueDueRuns")
                    .getAnnotation(Scheduled.class);
            CronExpression cron = CronExpression.parse(scheduled.cron());
            ZonedDateTime beforeMidnight = Instant.parse("2026-12-29T23:56:30Z").atZone(ZoneId.of(scheduled.zone()));

            // Act: the next three runs.
            ZonedDateTime first = cron.next(beforeMidnight);
            ZonedDateTime second = cron.next(first);
            ZonedDateTime third = cron.next(second);

            // Assert: they are one minute apart and include the last minute of the UTC day.
            assertThat(List.of(first.toInstant(), second.toInstant(), third.toInstant())).containsExactly(
                    Instant.parse("2026-12-29T23:57:00Z"), Instant.parse("2026-12-29T23:58:00Z"),
                    Instant.parse("2026-12-29T23:59:00Z"));
        }
    }

    @Nested
    @DisplayName("Clearing the checked days while the daily duty runs are turned off")
    class ClearCheckedDaysWhileOff {

        @Test
        @DisplayName("A server with the runs turned off forgets which days were checked")
        void settingOff_clearsTheCheckedDays() {
            // Arrange: the daily duty runs are turned off.
            properties.setDailyDutyRunsEnabled(false);

            // Act: the clear runs.
            scheduler.clearCheckedDaysWhileOff();

            // Assert: the checked days are cleared.
            verify(dutyService).clearCheckedDays();
        }

        @Test
        @DisplayName("A server with the runs turned on keeps the checked days")
        void settingOn_clearsNothing() {
            // Arrange: the daily duty runs are turned on.

            // Act: the clear runs.
            scheduler.clearCheckedDaysWhileOff();

            // Assert: nothing is cleared.
            verifyNoInteractions(dutyService);
        }

        @Test
        @DisplayName("A clear that fails does not fail the job")
        void clearFails_doesNotThrow() {
            // Arrange: the runs are off and the database does not answer.
            properties.setDailyDutyRunsEnabled(false);
            when(dutyService.clearCheckedDays()).thenThrow(new QueryTimeoutException("timeout"));

            // Act and Assert: the job ends normally.
            assertThatCode(scheduler::clearCheckedDaysWhileOff).doesNotThrowAnyException();
            verify(dutyService).clearCheckedDays();
        }

        @Test
        @DisplayName("The clear runs at once and again after fifteen minutes, and never on a repeating schedule")
        void schedule_runsAtOnceAndAfterFifteenMinutes() throws NoSuchMethodException {
            // Arrange: the job's method.
            Method clear = AgentDutyRunScheduler.class.getMethod("clearCheckedDaysWhileOff");

            // Act: read its schedules.
            Scheduled[] schedules = clear.getAnnotationsByType(Scheduled.class);

            // Assert: two delays, and no cron, rate or fixed delay.
            assertThat(schedules)
                    .extracting(Scheduled::initialDelay, Scheduled::initialDelayString)
                    .containsExactlyInAnyOrder(tuple(0L, ""), tuple(-1L, "PT15M"));
            assertThat(schedules).allSatisfy((Scheduled schedule) -> {
                assertThat(schedule.cron()).isEmpty();
                assertThat(schedule.fixedRate()).isEqualTo(-1L);
                assertThat(schedule.fixedRateString()).isEmpty();
                assertThat(schedule.fixedDelay()).isEqualTo(-1L);
                assertThat(schedule.fixedDelayString()).isEmpty();
            });
        }
    }

    // An active duty of its own organization that is due from today at 06:30, has no settled day and whose ended day
    // is already checked.
    private Duty.DutyBuilder<?, ?> aDueDuty() {
        return Duty.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID()).status(DutyStatus.ACTIVE)
                .startTime(LocalTime.of(6, 30)).dueFrom(TODAY).lastCheckedDay(TODAY.minusDays(1));
    }
}
