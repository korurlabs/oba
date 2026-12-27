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
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.mapper.FactMapper;
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.apps.otak.fact.service.FactService;
import com.korur.oba.apps.otak.fact.validator.FactValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Stores proposed versions of facts, each with the next number of its fact and a record of who proposed it.
 *
 * Bigger picture:
 * Writes on one fact run in turn, because each holds the lock on its row. So two proposals at the same moment never
 * get the same number and never both stay open.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Service
@RequiredArgsConstructor
public class FactServiceImpl implements FactService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(FactServiceImpl.class);

    private final FactRepository factRepository;
    private final FactVersionRepository factVersionRepository;
    private final FactMapper factMapper;
    private final FactValidator factValidator;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public FactVersionResponse propose(UUID organizationId, User user, FactCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.PROPOSING_FACT,
                request.ownerUserId(), request.endDate());
        // Refuse an unsuitable owner or a past end date before anything is written.
        factValidator.ensureOwnerIsActivePersonWithAccess(organizationId, request.ownerUserId());
        factValidator.ensureEndDateNotPast(request.endDate());

        // Create the fact when its key is new, then lock it. Loading it any earlier could leave its counter stale.
        factRepository.insertIfAbsent(organizationId, request.key());
        Fact fact = factValidator.ensureFactForUpdate(organizationId, request.key());
        // One proposal at a time waits for a decision; the lock keeps a simultaneous one from slipping in.
        factValidator.ensureNoOpenProposal(organizationId, fact.getId());

        // Give the version the next number of its fact, and record who proposed it.
        FactVersion version = factMapper.toEntity(organizationId, request);
        fact.setLatestVersionNumber(fact.getLatestVersionNumber() + 1);
        version.setFact(fact);
        version.setVersionNumber(fact.getLatestVersionNumber());
        version.setStatus(FactStatus.PROPOSED);
        version.setProposedByUserId(user.getId());
        // Flushed here, so a write the database refuses is never logged as proposed.
        version = factVersionRepository.saveAndFlush(version);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.FACT_PROPOSED,
                fact.getId(), version.getId(), version.getVersionNumber());
        FactVersionResponse response = factMapper.toVersionResponse(version);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.FACT_PROPOSAL_COMPLETED,
                fact.getId());
        return response;
    }
}
