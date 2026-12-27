package com.korur.oba.apps.otak.fact.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.service.FactServiceLogConstant;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.mapper.FactMapper;
import com.korur.oba.apps.otak.fact.service.FactQueryService;
import com.korur.oba.apps.otak.fact.validator.FactValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reads the version of a fact that is valid today, and for public content only when that version is public.
 *
 * Bigger picture:
 * Every check runs before the version is mapped, so a refused read returns nothing of the fact. The reads take no lock
 * and never wait for a decision. They map inside the transaction, because the fact of a version loads lazily.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FactQueryServiceImpl implements FactQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(FactQueryServiceImpl.class);

    private final FactMapper factMapper;
    private final FactValidator factValidator;
    private final LoggingService loggingService;

    @Override
    public FactVersionResponse getValid(UUID organizationId, String key) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.READING_VALID_FACT);
        // Find the fact of the key within the organization.
        Fact fact = factValidator.ensureFactExists(organizationId, key);
        // Only an approved version that has not ended may be stated as true.
        FactVersion version = factValidator.ensureValidVersion(organizationId, fact.getId());

        // Show the version with the key of its fact.
        FactVersionResponse response = factMapper.toVersionResponse(version);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.VALID_FACT_READ,
                fact.getId(), version.getId(), version.getVersionNumber());
        return response;
    }

    @Override
    public FactVersionResponse getValidPublic(UUID organizationId, String key) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.READING_VALID_PUBLIC_FACT);
        // Find the fact of the key within the organization.
        Fact fact = factValidator.ensureFactExists(organizationId, key);
        // Only an approved version that has not ended may be stated as true.
        FactVersion version = factValidator.ensureValidVersion(organizationId, fact.getId());
        // An internal version is refused. An older public one is no substitute, because its text no longer holds.
        factValidator.ensurePublic(version);

        // Show the version with the key of its fact.
        FactVersionResponse response = factMapper.toVersionResponse(version);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.VALID_PUBLIC_FACT_READ,
                fact.getId(), version.getId(), version.getVersionNumber());
        return response;
    }
}
