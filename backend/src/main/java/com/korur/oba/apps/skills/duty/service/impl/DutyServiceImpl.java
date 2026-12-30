package com.korur.oba.apps.skills.duty.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.apps.skills.duty.constant.service.DutyServiceLogConstant;
import com.korur.oba.apps.skills.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyStartRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.skills.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.mapper.DutyMapper;
import com.korur.oba.apps.skills.duty.repository.DutyRepository;
import com.korur.oba.apps.skills.duty.service.DutyService;
import com.korur.oba.apps.skills.duty.validator.DutyValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Creates, changes, starts and stops duties for a person. A start records from which day the duty is due, and a stop
 * also ends the open run of the duty through {@link AgentRunService}. For the server itself it settles the day whose
 * daily start of a duty is done, and the day on which a duty was checked for a day without a run, and it clears the
 * checked days of all duties.
 *
 * Bigger picture:
 * In a write for a person every check runs before a duty is built or touched, so a refused request stores nothing.
 * A change of the fields takes no row lock: the version of the duty already refuses the second of two simultaneous
 * changes. A start and a stop do lock the row, so they run one after the other and each decides on the newest state. A
 * stop therefore does not fail on a change saved at the same moment, and a change based on the duty before it was
 * stopped cannot make it active again. A start that waits for a stop is refused when that stop changed the duty. A stop
 * of a stopped duty raises no version, so a start that waits for it can still take effect. A stop and the cancel of the
 * run are one transaction, so both take effect or neither does. Settling a day takes no user and checks no access. It
 * is one update in the caller's transaction that leaves the version alone, so it does not disturb a person's change.
 * Clearing the checked days is such an update too, over all organizations, and needs no transaction of the caller.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-30
 */
@Service
@RequiredArgsConstructor
public class DutyServiceImpl implements DutyService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyServiceImpl.class);

    private final DutyRepository dutyRepository;
    private final DutyValidator dutyValidator;
    private final DutyMapper dutyMapper;
    private final AgentValidator agentValidator;
    private final AgentRunService agentRunService;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DutyDetailResponse createDuty(User user, UUID organizationId, DutyCreateRequest request) {
        // Record that a duty is about to be created; it has no id yet, and the log context says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_CREATING);
        // A duty sets what an agent does every day, so only a person creates one, whatever role an agent has.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);
        // Refuse an agent that could not do the runs.
        dutyValidator.ensureAgentUsable(organizationId, request.agentUserId());
        // Refuse a named person who could not act when the duty needs attention.
        dutyValidator.ensureNamedUserUsable(organizationId, request.namedUserId());
        // Refuse a repository that is not the organization's own or takes no new work.
        dutyValidator.ensureRepositoryUsable(organizationId, request.repositoryId());
        // Build the duty from what the person chose; it starts stopped.
        Duty duty = dutyMapper.toEntity(organizationId, request);
        // Whoever creates the duty answers for what its agent does.
        duty.setApproverUserId(user.getId());
        // Write the duty now, so the answer carries its generated id and times.
        Duty savedDuty = dutyRepository.saveAndFlush(duty);
        // Record the new duty with its weekly limit of ticket starts, because the row keeps only the last limit.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_STORED, savedDuty.getId(),
                savedDuty.getMaxTicketStartsPerWeek());
        // Show the new duty with the names of its agent, its people and its repository.
        DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(savedDuty);
        // Record that the duty was created.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_CREATED, savedDuty.getId());
        return dutyDetail;
    }

    @Override
    @Transactional
    public DutyDetailResponse updateDuty(User user, UUID organizationId, UUID dutyId, DutyUpdateRequest request) {
        // Record which duty is about to change; the log context already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_UPDATING, dutyId);
        // A duty sets what an agent does every day, so only a person changes one, whatever role an agent has.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);
        // Only a duty of the organization may be changed; any other id is refused as not found.
        Duty duty = dutyValidator.ensureDutyExists(organizationId, dutyId);
        // Refuse the change when someone saved the duty after this client read it.
        dutyValidator.ensureVersion(duty, request.version());
        // Refuse a new agent, named person or repository the duty cannot use.
        dutyValidator.ensureChangedReferencesUsable(duty, request);
        // Keep who approved the duty until now, its version and its weekly limit, because the change replaces them.
        UUID previousApproverUserId = duty.getApproverUserId();
        long previousVersion = duty.getVersion();
        int previousTicketStartsPerWeek = duty.getMaxTicketStartsPerWeek();
        // Replace everything a person may set.
        dutyMapper.updateEntity(duty, request);
        // Whoever changes the duty answers for what its agent does from now on.
        duty.setApproverUserId(user.getId());
        // Write the change now, so the answer carries the new version and the time of the change.
        Duty savedDuty = dutyRepository.saveAndFlush(duty);
        // Record who approved the duty before and its old and new weekly limit, because the row keeps only the last
        // approver and limit, and a raised limit lets the duty start more work.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_SAVED, dutyId,
                previousApproverUserId, previousVersion, savedDuty.getVersion(), previousTicketStartsPerWeek,
                savedDuty.getMaxTicketStartsPerWeek());
        // Show the changed duty with the names of its agent, its people and its repository.
        DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(savedDuty);
        // Record that the duty was changed.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_UPDATED, dutyId);
        return dutyDetail;
    }

    @Override
    @Transactional
    public DutyDetailResponse startDuty(User user, UUID organizationId, UUID dutyId, DutyStartRequest request) {
        // Record which duty is about to start; the log context already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_STARTING, dutyId);
        // A started duty lets an agent work every day, so only a person starts one, whatever role an agent has.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);
        // Wait for a change, start or stop that is being saved, so the start decides on the newest state.
        Duty duty = dutyValidator.ensureDutyExistsForUpdate(organizationId, dutyId);
        // Refuse the start when the duty is no longer the one this person read.
        dutyValidator.ensureVersion(duty, request.version());
        // Keep who approved the duty until now and its version, because the start may replace both.
        UUID previousApproverUserId = duty.getApproverUserId();
        long previousVersion = duty.getVersion();
        // Find the first day the duty is due, so the days it was not active are not caught up.
        LocalDate firstDueDay = selectFirstDueDay(duty);
        // Make the duty active from that day, unless it already is active.
        activateDuty(user, duty, firstDueDay);
        // Write the start now, so the answer carries the new version; a duty that was already active is not written.
        Duty savedDuty = dutyRepository.saveAndFlush(duty);
        // Record who approved the duty before, because the row names only the last approver.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_START_SAVED, dutyId,
                previousApproverUserId, previousVersion, savedDuty.getVersion());
        // Show the active duty with the names of its agent, its people and its repository.
        DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(savedDuty);
        // Record that the duty was started.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_STARTED, dutyId);
        return dutyDetail;
    }

    @Override
    @Transactional
    public DutyDetailResponse stopDuty(User user, UUID organizationId, UUID dutyId) {
        // Record which duty is about to stop; the log context already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_STOPPING, dutyId);
        // Whether an agent goes on working is up to people, so only a person stops a duty, whatever role an agent has.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_DUTY_MANAGE);
        // Wait for a change or start that is being saved, so the stop applies to the newest state.
        Duty duty = dutyValidator.ensureDutyExistsForUpdate(organizationId, dutyId);
        // Keep the status and the version the duty had until now, because the stop may replace both.
        DutyStatus previousStatus = duty.getStatus();
        long previousVersion = duty.getVersion();
        // Stop the duty whatever its status was; its approver stays.
        duty.setStatus(DutyStatus.STOPPED);
        // Write the stop now, so the answer carries the new version; a duty that was already stopped is not written.
        Duty savedDuty = dutyRepository.saveAndFlush(duty);
        // Record the status before, because the row holds only the last one.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_STOP_SAVED, dutyId,
                previousStatus, previousVersion, savedDuty.getVersion());
        // End the run that is still open, so the agent does no more work for the duty; a duty that was already stopped
        // can have one left over.
        agentRunService.cancelOpenRunsOfDuty(organizationId, dutyId, AgentRunConstant.REASON_DUTY_STOPPED);
        // Show the stopped duty with the names of its agent, its people and its repository.
        DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(savedDuty);
        // Record that the duty was stopped.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_STOPPED, dutyId);
        return dutyDetail;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean settleRunDay(UUID organizationId, UUID dutyId, LocalDate day) {
        // Record which day of which duty is about to be settled.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.RUN_DAY_SETTLING, day, dutyId);
        // Only the first call for the day changes the row, so two servers cannot both act on it.
        boolean settled = dutyRepository.settleRunDay(dutyId, organizationId, day) == 1;
        // Record whether this call settled the day, to explain a caller that does nothing for it.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.RUN_DAY_SETTLE_ANSWERED, day,
                dutyId, settled);
        return settled;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean settleCheckedDay(UUID organizationId, UUID dutyId, LocalDate day) {
        // Record which checked day of which duty is about to be settled.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.CHECKED_DAY_SETTLING, day, dutyId);
        // Only the first call for the day changes the row, so two servers cannot both act on the same check.
        boolean settled = dutyRepository.settleCheckedDay(dutyId, organizationId, day) == 1;
        // Record whether this call settled the day, to explain a caller that does nothing for it.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.CHECKED_DAY_SETTLE_ANSWERED, day,
                dutyId, settled);
        return settled;
    }

    @Override
    @Transactional
    public int clearCheckedDays() {
        // Record that the checked days of all organizations are about to be cleared.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.CHECKED_DAYS_CLEARING);
        // Remove every checked day at once, so no duty keeps a day from an earlier period of checking.
        int clearedDutyCount = dutyRepository.clearCheckedDays();
        // Record how many duties had a checked day.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.CHECKED_DAYS_CLEARED,
                clearedDutyCount);
        return clearedDutyCount;
    }

    /**
     * Purpose:
     * Answers from which day a duty that starts now is due: today when its start time has not passed yet, otherwise
     * tomorrow.
     *
     * Bigger picture:
     * The day and the start time are both in UTC, not in the business zone. The clock is read once, so a start around
     * midnight cannot combine the day before with the time after it. A start exactly at the start time still counts for
     * today.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param duty the duty that starts
     * @return the first calendar day in UTC on which the duty is due
     */
    private LocalDate selectFirstDueDay(Duty duty) {
        // Record for which duty the first day is worked out.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.FIRST_DUE_DAY_SELECTING,
                duty.getId());
        // Take the day and the time of day from the same moment.
        OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);
        LocalDate firstDueDay;
        // A start time that has passed today is not caught up, so the duty is first due tomorrow.
        if (now.toLocalTime().isAfter(duty.getStartTime())) {
            firstDueDay = now.toLocalDate().plusDays(1);
        } else {
            firstDueDay = now.toLocalDate();
        }
        // Record the day, to explain why a duty did not run on the day it was started.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.FIRST_DUE_DAY_SELECTED,
                duty.getId(), firstDueDay);
        return firstDueDay;
    }

    /**
     * Purpose:
     * Makes a duty that is not active yet active and due from the given day, with the person who starts it as its
     * approver.
     *
     * Bigger picture:
     * An active duty is left as it is, so a repeated start replaces neither its approver nor its first due day, and
     * does not fail on an agent, a named person or a repository that became unusable later.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-29
     * @param user        the person who starts the duty
     * @param duty        the locked duty, in the version the person read
     * @param firstDueDay the calendar day in UTC from which the duty is due when this start makes it active
     */
    private void activateDuty(User user, Duty duty, LocalDate firstDueDay) {
        // Keep the status the duty had until now for the closing log line.
        DutyStatus previousStatus = duty.getStatus();
        // Record which duty is about to become active and what it was.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_ACTIVATING, duty.getId(),
                previousStatus);
        // Only a duty that is not active yet needs usable references, a new approver and a new first due day.
        if (previousStatus != DutyStatus.ACTIVE) {
            // Refuse an agent that could not do the runs now.
            dutyValidator.ensureAgentUsable(duty.getOrganizationId(), duty.getAgentUserId());
            // Refuse a named person who could not act now when the duty needs attention.
            dutyValidator.ensureNamedUserUsable(duty.getOrganizationId(), duty.getNamedUserId());
            // Refuse a repository that takes no new work now.
            dutyValidator.ensureRepositoryUsable(duty.getOrganizationId(), duty.getRepositoryId());
            // Whoever starts the duty answers for what its agent does from now on.
            duty.setApproverUserId(user.getId());
            // Replace the day of an earlier start, so the days in between are not caught up.
            duty.setDueFrom(firstDueDay);
            duty.setStatus(DutyStatus.ACTIVE);
        }
        // Record that the duty is active, with the status before, which tells a repeated start apart.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_ACTIVATED, duty.getId(),
                previousStatus);
    }
}
