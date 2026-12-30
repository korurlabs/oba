package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentDutyRunServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentDutyRunService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.duty.service.DutyService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

/**
 * Purpose:
 * Queues the daily run of a duty under the lock of the duty.
 *
 * Bigger picture:
 * The duty is locked before its run is stored, as everywhere, so two writes never wait for each other. The fire lock
 * of the agent is never taken here, because a fire takes that lock before the duty. No exception is caught: a failure
 * rolls back the settled day together with the run, so the day can be tried again.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@Service
@RequiredArgsConstructor
public class AgentDutyRunServiceImpl implements AgentDutyRunService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentDutyRunServiceImpl.class);

    private final AgentRunRepository agentRunRepository;
    private final AgentRunValidator agentRunValidator;
    private final DutyQueryService dutyQueryService;
    private final DutyService dutyService;
    private final OrganizationQueryService organizationQueryService;
    private final AgentRoutineService agentRoutineService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public boolean queueDailyRun(UUID organizationId, UUID dutyId) {
        // Record which duty is asked for; no request names its organization.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.DAILY_RUN_QUEUING,
                organizationId, dutyId);
        // Hold the duty and read it as it is now, so a stop or another server's start that came first counts.
        Duty duty = findDutyUnderItsLock(organizationId, dutyId);
        // Read the time only now: a call that waited for the lock over midnight must not start the day before.
        LocalDateTime nowInUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        // The duty must be due and free to work today.
        boolean dutyMayStart = isDutyAllowedToStart(duty, nowInUtc);
        // The run spends a session of the agent's owner, so there must be one.
        UUID ownerUserId = findOwnerOfAStartableAgent(dutyMayStart, duty);
        // Use up the day and store its run together, so the day never gets a second run.
        boolean runQueued = queueRunOfTheDay(ownerUserId, duty, nowInUtc.toLocalDate());
        // Record whether the duty got its run, to explain a day without one.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.DAILY_RUN_ANSWERED,
                organizationId, dutyId, runQueued);
        return runQueued;
    }

    /** The duty as stored now, locked until the transaction ends; null when the organization has no such duty. */
    private Duty findDutyUnderItsLock(UUID organizationId, UUID dutyId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.DUTY_FINDING, dutyId);
        Duty duty = null;
        // Read the duty only after its lock: a duty read before it would keep its old state.
        if (dutyQueryService.lockDuty(organizationId, dutyId)) {
            duty = dutyQueryService.findDuty(organizationId, dutyId).orElse(null);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.DUTY_LOOKED_UP, dutyId,
                duty != null);
        return duty;
    }

    /** Whether the duty may start its run of today; the validator logs the reason when it may not. */
    private boolean isDutyAllowedToStart(Duty duty, LocalDateTime nowInUtc) {
        // A duty that is gone starts nothing.
        if (duty == null) {
            return false;
        }
        UUID organizationId = duty.getOrganizationId();
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.START_CHECKING,
                duty.getId());
        // The organization is active, the start is due and not settled, no run is open and the day has a run left.
        // The day starts at midnight in UTC, the zone of the duty's start time.
        boolean mayStart = agentRunValidator.isOrganizationOfDutyActive(
                        organizationQueryService.findOrganizationStatus(organizationId).orElse(null), duty)
                && agentRunValidator.isDailyStartDue(duty, nowInUtc)
                && agentRunValidator.isDutyWithoutOpenRun(duty,
                        agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(organizationId, duty.getId(),
                                AgentRunConstant.OPEN_STATES))
                && agentRunValidator.isDailyRunLeft(duty, agentRunRepository.countRunsOfDutySince(organizationId,
                        duty.getId(), nowInUtc.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant()));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.START_CHECKED,
                duty.getId(), mayStart);
        return mayStart;
    }

    /** The person the duty's agent runs for; null when the duty may not start or its agent can not be started. */
    private UUID findOwnerOfAStartableAgent(boolean dutyMayStart, Duty duty) {
        // The lookup logs an agent that can not be started, so it is asked only for a duty that would start.
        if (!dutyMayStart) {
            return null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.OWNER_FINDING,
                duty.getId());
        UUID ownerUserId = agentRoutineService.findFiringOwner(duty.getOrganizationId(), duty.getAgentUserId())
                .orElse(null);
        // Without an owner the duty stays due, so it can still start today once its agent can be started again.
        if (!agentRunValidator.isAgentOfDutyStartable(ownerUserId, duty)) {
            return null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.OWNER_LOOKED_UP,
                duty.getId(), ownerUserId);
        return ownerUserId;
    }

    /** Settles the day and stores its run; false when no run may start or the day was settled before. */
    private boolean queueRunOfTheDay(UUID ownerUserId, Duty duty, LocalDate today) {
        // Without a person to run for, the day stays open.
        if (ownerUserId == null) {
            return false;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.RUN_STORING,
                duty.getId(), today);
        // Only the call that settles the day may start its run.
        if (!dutyService.settleRunDay(duty.getOrganizationId(), duty.getId(), today)) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.RUN_NOT_STORED,
                    duty.getId(), today);
            return false;
        }
        // Write the run at once, so a second open run of the duty fails here and not at the commit.
        AgentRun run = agentRunRepository.saveAndFlush(AgentRun.builder()
                .organizationId(duty.getOrganizationId())
                .dutyId(duty.getId())
                .agentUserId(duty.getAgentUserId())
                .agentOwnerUserId(ownerUserId)
                .kind(AgentRunKind.DUTY)
                .build());
        // The agent is fired only after the commit, so its session never looks for a run that is not stored.
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(duty.getOrganizationId(),
                duty.getAgentUserId()));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentDutyRunServiceLogConstant.DAILY_RUN_QUEUED,
                run.getId(), duty.getOrganizationId(), duty.getId(), duty.getAgentUserId(), today);
        return true;
    }
}
