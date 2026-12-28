package com.korur.oba.apps.kaya.duty.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.constant.service.DutyServiceLogConstant;
import com.korur.oba.apps.kaya.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.mapper.DutyMapper;
import com.korur.oba.apps.kaya.duty.repository.DutyRepository;
import com.korur.oba.apps.kaya.duty.service.DutyService;
import com.korur.oba.apps.kaya.duty.validator.DutyValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Changes duties for a person through the duty validator and the duty mapper.
 *
 * Bigger picture:
 * Every check runs before the duty is touched, so a refused change stores nothing. No row lock is taken: the version
 * of the duty already refuses the second of two simultaneous changes.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
@Service
@RequiredArgsConstructor
public class DutyServiceImpl implements DutyService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyServiceImpl.class);

    private final DutyRepository dutyRepository;
    private final DutyValidator dutyValidator;
    private final DutyMapper dutyMapper;
    private final AgentValidator agentValidator;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DutyDetailResponse updateDuty(User user, UUID organizationId, UUID dutyId, DutyUpdateRequest request) {
        // Record which duty is about to change; the log context already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_UPDATING, dutyId);
        // A duty sets what an agent does every day, so only a person changes one, whatever role an agent has.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_DUTY_MANAGE);
        // Only a duty of the organization may be changed; any other id is refused as not found.
        Duty duty = dutyValidator.ensureDutyExists(organizationId, dutyId);
        // Refuse the change when someone saved the duty after this client read it.
        dutyValidator.ensureVersion(duty, request.version());
        // Refuse a new agent, named person or repository the duty cannot use.
        dutyValidator.ensureChangedReferencesUsable(duty, request);
        // Keep who approved the duty until now and its version, because the save replaces both.
        UUID previousApproverUserId = duty.getApproverUserId();
        long previousVersion = duty.getVersion();
        // Replace everything a person may set.
        dutyMapper.updateEntity(duty, request);
        // Whoever changes the duty answers for what its agent does from now on.
        duty.setApproverUserId(user.getId());
        // Write the change now, so the answer carries the new version and the time of the change.
        Duty savedDuty = dutyRepository.saveAndFlush(duty);
        // Record who approved the duty before, because the row names only the last approver.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_SAVED, dutyId,
                previousApproverUserId, previousVersion, savedDuty.getVersion());
        // Show the changed duty with the names of its agent, its people and its repository.
        DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(savedDuty);
        // Record that the duty was changed.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_UPDATED, dutyId);
        return dutyDetail;
    }
}
