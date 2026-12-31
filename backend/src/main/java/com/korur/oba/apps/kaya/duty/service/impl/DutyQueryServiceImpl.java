package com.korur.oba.apps.kaya.duty.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.constant.service.DutyServiceLogConstant;
import com.korur.oba.apps.kaya.duty.dto.request.DutyQueryRequest;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.dto.response.DutyListResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.duty.mapper.DutyMapper;
import com.korur.oba.apps.kaya.duty.repository.DutyRepository;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.duty.validator.DutyValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads duties for a person, one through the duty validator and a page of them through the duty repository, and shapes
 * them with the duty mapper. For another Kaya domain it finds, loads or locks a duty, and for a job of the server it
 * lists the due duties of all organizations.
 *
 * Bigger picture:
 * In a read for a person an agent is refused before the lookup, so a refused read tells nothing about a duty, not even
 * whether it exists. One read-only transaction covers the duties and the names the mapper looks up for them. The lock
 * is the exception: it runs in the caller's read-write transaction, which holds it.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-31
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DutyQueryServiceImpl implements DutyQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyQueryServiceImpl.class);

    private final DutyRepository dutyRepository;
    private final DutyValidator dutyValidator;
    private final DutyMapper dutyMapper;
    private final AgentValidator agentValidator;
    private final SortResolver sortResolver;
    private final LoggingService loggingService;

    @Override
    public DutyDetailResponse getDuty(User user, UUID organizationId, UUID dutyId) {
        // Record which duty is asked for; the log context already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_READING, dutyId);
        // A duty sets what an agent does every day, so only a person reads one here, whatever role an agent has.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_DUTY_MANAGE);
        // Only a duty of the organization may be read; any other id is refused as not found.
        Duty duty = dutyValidator.ensureDutyExists(organizationId, dutyId);
        // Show the duty with the names of its agent, its people and its repository.
        DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(duty);
        // Record that the duty was read.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_READ, dutyId);
        return dutyDetail;
    }

    @Override
    public Page<DutyListResponse> listDuties(User user, UUID organizationId, DutyQueryRequest request) {
        // Record which page is asked for; the log context already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTIES_LISTING,
                request.getPage(), request.getAmount());
        // A duty sets what an agent does every day, so only a person lists them here, whatever role an agent has.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_DUTY_MANAGE);
        // The page to read, always newest first.
        Pageable pageable = sortResolver.toPageable(request);
        // Only the duties of the organization are read and counted; those of another one stay unseen.
        Page<Duty> duties = dutyRepository.findByOrganizationId(organizationId, pageable);
        // Show the whole page at once, so its names are looked up together instead of once per duty.
        List<DutyListResponse> rows = dutyMapper.toListResponses(organizationId, duties.getContent());
        // Record how many duties came back, to explain a list that looks too short.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTIES_LISTED, rows.size());
        // The rows keep the paging and the total of the stored page.
        return new PageImpl<>(rows, duties.getPageable(), duties.getTotalElements());
    }

    @Override
    public Optional<Duty> findDuty(UUID organizationId, UUID dutyId) {
        // Record which duty is looked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_FINDING, dutyId);
        // Only a duty of the organization is found; any other id is an empty answer.
        Optional<Duty> duty = dutyRepository.findByIdAndOrganizationId(dutyId, organizationId);
        // Record whether the duty was there.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_LOOKED_UP, dutyId,
                duty.isPresent());
        return duty;
    }

    @Override
    public Duty getEntityById(UUID organizationId, UUID dutyId) {
        // Record which duty is asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_READING, dutyId);
        // Only a duty of the organization may be read; any other id is refused as not found.
        Duty duty = dutyValidator.ensureDutyExists(organizationId, dutyId);
        // Record that the duty was read.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_READ, dutyId);
        return duty;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockDuty(UUID organizationId, UUID dutyId) {
        // Record which duty is about to be locked, to explain a caller that waits here.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_LOCKING, dutyId);
        // Wait for a change of the duty that is being saved, then hold its row until the caller's transaction ends.
        boolean locked = dutyRepository.lockByIdAndOrganizationId(dutyId, organizationId).isPresent();
        // Record whether there was a duty to lock.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_LOCK_ANSWERED, dutyId,
                locked);
        return locked;
    }

    @Override
    public List<Duty> listActiveDutiesDueBy(LocalDate day) {
        // Record for which day the due duties are asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUE_DUTIES_LISTING, day);
        // A job has no organization, so the active duties of every organization are read.
        List<Duty> dueDuties = dutyRepository.findAllByStatusAndDueFromLessThanEqualOrderByIdAsc(DutyStatus.ACTIVE,
                day);
        // Record how many duties are due, to explain a day on which nothing starts.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUE_DUTIES_LISTED,
                dueDuties.size(), day);
        return dueDuties;
    }
}
