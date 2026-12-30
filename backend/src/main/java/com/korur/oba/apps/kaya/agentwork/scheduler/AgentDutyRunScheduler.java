package com.korur.oba.apps.kaya.agentwork.scheduler;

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
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.scheduler.AgentDutyRunSchedulerLogConstant;
import com.korur.oba.apps.kaya.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.kaya.agentwork.service.AgentDutyRunService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

/**
 * Purpose:
 * Queues the daily run of every due duty through {@link AgentDutyRunService#queueDailyRun}, one duty per transaction.
 *
 * Bigger picture:
 * Every instance runs the job. The service decides under the lock of the duty, so two instances queue one run. A duty
 * that failed or was held back stays due and is asked again every minute until its UTC day ends.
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
    private final AgentRunValidator agentRunValidator;
    private final AgentDutyRunService agentDutyRunService;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Logs once whether the server starts duties, because the job starts nothing while it is turned off.
     *
     * Bigger picture:
     * The job is off until a person turns it on. When an active duty gets no run, this line tells the operator
     * whether the server starts duties at all, before anyone looks for a fault in the duty or its agent.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     */
    @EventListener(ApplicationReadyEvent.class)
    public void logStateOnApplicationReady() {
        // Tell the operator once whether this server starts duties.
        logWhetherDutiesAreStarted();
    }

    /**
     * Purpose:
     * Asks for the run of today for every duty whose start time has come; does nothing while it is turned off.
     *
     * Bigger picture:
     * It looks every minute, because a start time is set to the minute and a duty of 23:57 must be seen before its UTC
     * day ends. A start missed while the server was down is caught up on the same UTC day; earlier days are dropped.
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
            // The duties whose start time has come today; none while the job is turned off or when they cannot be read.
            List<Duty> dueDuties = findDueDuties();
            // Ask for each duty on its own, so one failure stops no other duty, and log how it went.
            queueRunOfEachDueDuty(dueDuties);
        } finally {
            // The scheduler thread is reused, so the next job must not log under this request id.
            LoggingMdc.clearManagedContext();
        }
    }

    // Names the schedule while the job is turned on, and says that no duty is started while it is off.
    private void logWhetherDutiesAreStarted() {
        // Only a job that is turned on has a schedule worth naming.
        if (agentRunProperties.isDailyDutyRunsEnabled()) {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.ENABLED,
                    AgentRunConstant.DUTY_RUN_CRON, BusinessCalendar.SCHEDULER_ZONE_ID);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.DISABLED);
        }
    }

    // The active duties whose daily start is due now and not settled; none while the job is turned off.
    private List<Duty> findDueDuties() {
        // Each run spends a session of a person, so nothing is read or started until a person turns the job on.
        if (!agentRunProperties.isDailyDutyRunsEnabled()) {
            return List.of();
        }
        // One moment for the whole job, in the zone of the duties' start times and days.
        LocalDateTime nowInUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.DUTIES_FINDING,
                nowInUtc);
        try {
            List<Duty> activeDuties = dutyQueryService.listActiveDutiesDueBy(nowInUtc.toLocalDate());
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
            // caller to rethrow to, and the job reads the duties again the next minute.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, AgentDutyRunSchedulerLogConstant.DUTIES_NOT_READ, e,
                    nowInUtc.toLocalDate());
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
}
