package com.korur.oba.apps.skills.agentwork.scheduler;

// 1. Framework-level
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.scheduler.AgentDutyRunSchedulerLogConstant;
import com.korur.oba.apps.skills.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.skills.agentwork.service.AgentDutyRunService;
import com.korur.oba.apps.skills.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.apps.skills.duty.service.DutyService;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

/**
 * Purpose:
 * Queues the daily run of every due duty through {@link AgentDutyRunService#queueDailyRun} and checks the ended day of
 * every active duty through {@link AgentDutyRunService#checkEndedDay}, one duty per transaction. While the daily duty
 * runs are turned off it does neither, and clears the checked days of all duties instead.
 *
 * Bigger picture:
 * Every instance runs the job. The service decides under the lock of the duty, so two instances queue one run and ask
 * for one notice. A duty that failed or was held back stays due and is asked again every minute until its UTC day ends.
 * No day is watched while the runs are turned off, so a checked day must not outlive that time: it would make the first
 * check after the runs are turned on again tell a person about a day on which the server was not meant to start
 * anything.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@Component
@RequiredArgsConstructor
public class AgentDutyRunScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentDutyRunScheduler.class);

    private final AgentRunProperties agentRunProperties;
    private final DutyQueryService dutyQueryService;
    private final DutyService dutyService;
    private final AgentRunValidator agentRunValidator;
    private final AgentDutyRunService agentDutyRunService;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Logs once whether the server starts duties and checks their ended days, because the job does neither while it is
     * turned off.
     *
     * Bigger picture:
     * The job is off until a person turns it on. When an active duty gets no run, or nobody hears about a day without
     * one, this line tells the operator whether the server looks at duties at all, before anyone looks for a fault in
     * the duty or its agent.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     */
    @EventListener(ApplicationReadyEvent.class)
    public void logStateOnApplicationReady() {
        // Tell the operator once whether this server starts and checks duties.
        logWhetherDutiesAreStarted();
    }

    /**
     * Purpose:
     * Asks for the run of today for every duty whose start time has come, and then checks the day that ended for every
     * active duty where that was not done yet. While it is turned off it reads, starts and checks nothing.
     *
     * Bigger picture:
     * It looks every minute, because a start time is set to the minute and a duty of 23:57 must be seen before its UTC
     * day ends. A start missed while the server was down is caught up on the same UTC day; earlier days are dropped.
     * The starts come first, because a run has only its own day, while a check can wait for a later minute.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     */
    @Scheduled(cron = AgentRunConstant.DUTY_RUN_CRON, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void queueDueRuns() {
        // One request id for the whole job, so its log lines can be read together.
        LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
        try {
            // One moment for the whole job, so its starts and its checks agree on which day it is.
            LocalDateTime nowInUtc = findMomentOfTheJob();
            // The duties at work, read once for both; none while the job is turned off or when they cannot be read.
            List<Duty> activeDuties = findActiveDuties(nowInUtc);
            // Of those, the duties whose start time has come today and whose day is not settled.
            List<Duty> dueDuties = selectDueDuties(activeDuties, nowInUtc);
            // Ask for each duty on its own, so one failure stops no other duty, and log how it went.
            queueRunOfEachDueDuty(dueDuties);
            // Only after every start, look back at the day that ended, so that a check delays no run.
            checkEndedDayOfEachActiveDuty(activeDuties, nowInUtc);
        } finally {
            // The scheduler thread is reused, so the next job must not log under this request id.
            LoggingMdc.clearManagedContext();
        }
    }

    /**
     * Purpose:
     * Clears the checked days of all duties while the daily duty runs are turned off; does nothing while they are on.
     *
     * Bigger picture:
     * A duty without a checked day counts as never watched, so its first check after the runs are turned on again tells
     * nobody about the time they were off. The clear runs twice per server process: at once, and again after
     * {@link AgentRunConstant#DUTY_CHECK_CLEAR_DELAY}. During a rollout an old server with the setting on can still
     * store a checked day after the first clear. Left there, that day would cause a false notice when the runs are
     * turned on much later. It is not repeated after that: the setting changes only with a restart, and once the old
     * servers are gone no server stores a checked day while the setting is off. It is a schedule and no listener of the
     * server start, because it can wait for the lock of a duty and would hold back the readiness of the server.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     */
    @Scheduled(initialDelay = 0)
    @Scheduled(initialDelayString = AgentRunConstant.DUTY_CHECK_CLEAR_DELAY)
    public void clearCheckedDaysWhileOff() {
        // No request starts the clear, so it gets its own request id and its log lines can be read together.
        LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
        try {
            // Forget which days were checked, but only while no server is meant to check any.
            clearCheckedDaysUnlessTurnedOn();
        } finally {
            // The scheduler thread is reused, so the next job must not log under this request id.
            LoggingMdc.clearManagedContext();
        }
    }

    // Names the schedule while the job is turned on, and says what the server leaves out while it is off.
    private void logWhetherDutiesAreStarted() {
        // Only a job that is turned on has a schedule worth naming.
        if (agentRunProperties.isDailyDutyRunsEnabled()) {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.ENABLED,
                    AgentRunConstant.DUTY_RUN_CRON, BusinessCalendar.SCHEDULER_ZONE_ID);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.DISABLED);
        }
    }

    // The present moment in UTC, the zone of the duties' start times and days; null while the job is turned off.
    private LocalDateTime findMomentOfTheJob() {
        // Each run spends a session of a person, so nothing is read or started until a person turns the job on.
        if (!agentRunProperties.isDailyDutyRunsEnabled()) {
            return null;
        }
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    // The active duties whose first day has come; none without a moment to look at, or when they cannot be read.
    private List<Duty> findActiveDuties(LocalDateTime nowInUtc) {
        // Without a moment the job is turned off, so the database is not asked.
        if (nowInUtc == null) {
            return List.of();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.DUTIES_FINDING,
                nowInUtc);
        try {
            List<Duty> activeDuties = dutyQueryService.listActiveDutiesDueBy(nowInUtc.toLocalDate());
            loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER,
                    AgentDutyRunSchedulerLogConstant.ACTIVE_DUTIES_FOUND, activeDuties.size(), nowInUtc);
            return activeDuties;
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, and the job reads the duties again the next minute.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.DUTIES_NOT_READ, e,
                    nowInUtc.toLocalDate());
            return List.of();
        }
    }

    // The duties whose daily start is due now and not settled; none when they cannot be selected.
    private List<Duty> selectDueDuties(List<Duty> activeDuties, LocalDateTime nowInUtc) {
        // Without an active duty none is due; this is also the case while the job is turned off.
        if (activeDuties.isEmpty()) {
            return List.of();
        }
        try {
            List<Duty> dueDuties = new ArrayList<>();
            // Look at every active duty whose first day has come.
            for (Duty duty : activeDuties) {
                // Only spares a settled duty a lock every minute; the service decides again under the lock.
                if (agentRunValidator.isDailyStartDue(duty, nowInUtc)) {
                    dueDuties.add(duty);
                }
            }
            loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.DUTIES_FOUND,
                    dueDuties.size(), activeDuties.size(), nowInUtc);
            return dueDuties;
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, the ended days must still be checked, and the next minute selects again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                    AgentDutyRunSchedulerLogConstant.DUE_DUTIES_NOT_SELECTED, e, nowInUtc);
            return List.of();
        }
    }

    // Asks for the run of each due duty and logs how many were asked, queued and failed.
    private void queueRunOfEachDueDuty(List<Duty> dueDuties) {
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.RUNS_QUEUEING,
                dueDuties.size());
        int queued = 0;
        int failed = 0;
        // Ask for each due duty on its own and count the outcome for the closing log.
        for (Duty duty : dueDuties) {
            try {
                // Count only a run this call queued; a duty that is held back stays due.
                if (agentDutyRunService.queueDailyRun(duty.getOrganizationId(), duty.getId())) {
                    queued++;
                }
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has
                // no caller to rethrow to, the other duties must still start, and the duty stays due for the next
                // minute because its failed call stored nothing.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.DUTY_FAILED, e,
                        duty.getId(), duty.getOrganizationId());
            }
        }
        // Most minutes start nothing, so only a minute with a run or a failure is worth a line at info.
        if (queued > 0 || failed > 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.RUN_COMPLETED,
                    dueDuties.size(), queued, failed);
        } else {
            loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.RUN_COMPLETED,
                    dueDuties.size(), queued, failed);
        }
    }

    // Checks the ended day of each active duty where it is unchecked, and logs how many were checked, told and failed.
    private void checkEndedDayOfEachActiveDuty(List<Duty> activeDuties, LocalDateTime nowInUtc) {
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.ENDED_DAYS_CHECKING,
                activeDuties.size());
        int checked = 0;
        int noticesRequested = 0;
        int failed = 0;
        // Check each duty on its own, also one that is not due yet today, and count the outcome for the closing log.
        for (Duty duty : activeDuties) {
            try {
                // Only spares a checked duty a lock every minute; the service decides again under the lock.
                if (agentRunValidator.isEndedDayUnchecked(duty, nowInUtc.toLocalDate())) {
                    boolean noticeRequested = agentDutyRunService.checkEndedDay(duty.getOrganizationId(),
                            duty.getId());
                    checked++;
                    // Most ended days had their run, so only a day somebody is told about counts here.
                    if (noticeRequested) {
                        noticesRequested++;
                    }
                }
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has
                // no caller to rethrow to, the other duties must still be checked, and the day stays unchecked for
                // the next minute because the failed call stored nothing.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        AgentDutyRunSchedulerLogConstant.ENDED_DAY_CHECK_FAILED, e, duty.getId(),
                        duty.getOrganizationId());
            }
        }
        // Each duty is checked once a day, so only a minute with a check or a failure is worth a line at info.
        if (checked > 0 || failed > 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.ENDED_DAYS_CHECKED,
                    checked, noticesRequested, failed);
        } else {
            loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER,
                    AgentDutyRunSchedulerLogConstant.ENDED_DAYS_CHECKED, checked, noticesRequested, failed);
        }
    }

    // Clears the checked days of all duties while the job is turned off, and logs how many duties had one.
    private void clearCheckedDaysUnlessTurnedOn() {
        // A server that checks days needs them to tell no day twice, so a restart with the job on keeps them.
        if (agentRunProperties.isDailyDutyRunsEnabled()) {
            return;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER,
                AgentDutyRunSchedulerLogConstant.CHECKED_DAYS_CLEARING);
        try {
            int clearedDutyCount = dutyService.clearCheckedDays();
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.CHECKED_DAYS_CLEARED,
                    clearedDutyCount);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, and the second clear or the next start with the job off clears the days again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                    AgentDutyRunSchedulerLogConstant.CHECKED_DAYS_NOT_CLEARED, e);
        }
    }
}
