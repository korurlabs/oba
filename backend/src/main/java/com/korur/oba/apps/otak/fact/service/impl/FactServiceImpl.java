package com.korur.oba.apps.otak.fact.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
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
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Stores proposed versions of facts, each with the next number of its fact and a record of who proposed it. Stores the
 * decisions on them too: who approved or retired a version, and when.
 *
 * Bigger picture:
 * Writes on one fact run in turn, because each holds the lock on its row. So two proposals at the same moment never
 * get the same number and never both stay open, and two decisions never leave a fact with two approved versions.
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
    private final AgentValidator agentValidator;
    private final Clock clock;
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

    @Override
    @Transactional
    public FactVersionResponse approve(UUID organizationId, User user, UUID versionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.APPROVING_FACT_VERSION, versionId);
        // Agents may state an approved fact as true, so only a person approves one. A person may approve their own
        // proposal or one of an agent they own: what counts is that a person accepted the text, not who wrote it.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_FACT_DECIDE);

        // Lock the fact before its version is loaded, so the status checked below is the current one.
        Fact fact = factValidator.ensureFactOfVersionForUpdate(organizationId, versionId);
        FactVersion version = factValidator.ensureVersionExists(organizationId, versionId);
        // Only a version that still waits for a decision can be approved.
        factValidator.ensureProposed(version);

        // The new version takes over at the moment the earlier one ends, so both get the same moment.
        Instant decisionMoment = Instant.now(clock);
        // The earlier version goes first, because the database allows one approved version per fact at any moment.
        retireEarlierApprovedVersion(organizationId, fact, user, decisionMoment);

        // Record who accepted the text and when.
        version.setStatus(FactStatus.APPROVED);
        version.setApprovedByUserId(user.getId());
        version.setApprovedAt(decisionMoment);
        // Flushed here, so a write the database refuses is never logged as approved.
        version = factVersionRepository.saveAndFlush(version);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.FACT_VERSION_APPROVED,
                fact.getId(), version.getId(), version.getVersionNumber());
        FactVersionResponse response = factMapper.toVersionResponse(version);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.FACT_VERSION_APPROVAL_COMPLETED,
                versionId);
        return response;
    }

    @Override
    @Transactional
    public FactVersionResponse retire(UUID organizationId, User user, UUID versionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.RETIRING_FACT_VERSION, versionId);
        // Retiring decides what no longer counts as true, so only a person does it.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_FACT_DECIDE);

        // Lock the fact before its version is loaded, so the status checked below is the current one.
        Fact fact = factValidator.ensureFactOfVersionForUpdate(organizationId, versionId);
        FactVersion version = factValidator.ensureVersionExists(organizationId, versionId);
        // A retired version keeps the person and moment that ended it.
        factValidator.ensureNotRetired(version);

        // Kept for the log: only this tells a declined proposal from an approved text that was withdrawn.
        FactStatus previousStatus = version.getStatus();
        // Record who ended the version and when; an earlier approval stays on record.
        version.setStatus(FactStatus.RETIRED);
        version.setRetiredByUserId(user.getId());
        version.setRetiredAt(Instant.now(clock));
        // Flushed here, so a write the database refuses is never logged as retired.
        version = factVersionRepository.saveAndFlush(version);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.FACT_VERSION_RETIRED,
                fact.getId(), version.getId(), previousStatus);
        FactVersionResponse response = factMapper.toVersionResponse(version);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.FACT_VERSION_RETIREMENT_COMPLETED,
                versionId);
        return response;
    }

    /**
     * Ends the approved version that a newly approved one replaces. A fact approved for the first time has none.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    private void retireEarlierApprovedVersion(UUID organizationId, Fact fact, User user, Instant decisionMoment) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.RETIRING_EARLIER_APPROVED_VERSION,
                fact.getId());
        Optional<FactVersion> approvedVersion = factVersionRepository.findByFactIdAndOrganizationIdAndStatus(
                fact.getId(), organizationId, FactStatus.APPROVED);
        // Without an approved version nothing is replaced, so nothing is retired.
        if (approvedVersion.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.NO_EARLIER_APPROVED_VERSION,
                    fact.getId());
            return;
        }

        // Whoever approves the new version also ends the earlier one, which keeps its own approval on record.
        FactVersion earlierVersion = approvedVersion.get();
        earlierVersion.setStatus(FactStatus.RETIRED);
        earlierVersion.setRetiredByUserId(user.getId());
        earlierVersion.setRetiredAt(decisionMoment);
        // Flushed here, so the database no longer counts it as approved when the new version is written.
        factVersionRepository.saveAndFlush(earlierVersion);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.EARLIER_APPROVED_VERSION_RETIRED,
                fact.getId(), earlierVersion.getId());
    }
}
