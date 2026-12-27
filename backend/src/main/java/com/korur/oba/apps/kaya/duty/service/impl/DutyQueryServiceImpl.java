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
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.mapper.DutyMapper;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.duty.validator.DutyValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reads duties through the duty validator and shapes them with the duty mapper.
 *
 * Bigger picture:
 * One read-only transaction covers the duty and the names the mapper looks up for it.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DutyQueryServiceImpl implements DutyQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyQueryServiceImpl.class);

    private final DutyValidator dutyValidator;
    private final DutyMapper dutyMapper;
    private final LoggingService loggingService;

    @Override
    public DutyDetailResponse getDuty(UUID organizationId, UUID dutyId) {
        // Record which duty is asked for; the log context already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_READING, dutyId);
        // Only a duty of the organization may be read; any other id is refused as not found.
        Duty duty = dutyValidator.ensureDutyExists(organizationId, dutyId);
        // Show the duty with the names of its agent, its people and its repository.
        DutyDetailResponse dutyDetail = dutyMapper.toDetailResponse(duty);
        // Record that the duty was read.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DutyServiceLogConstant.DUTY_READ, dutyId);
        return dutyDetail;
    }
}
