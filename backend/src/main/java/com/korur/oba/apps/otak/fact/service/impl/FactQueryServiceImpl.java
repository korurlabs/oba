package com.korur.oba.apps.otak.fact.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.service.FactServiceLogConstant;
import com.korur.oba.apps.otak.fact.dto.request.FactQueryRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactPublicVersionResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.mapper.FactMapper;
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.apps.otak.fact.service.FactQueryService;
import com.korur.oba.apps.otak.fact.validator.FactValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads the version of a fact that is valid today, and for public content only when that version is public. Lists all
 * facts with all their versions for an administrator.
 *
 * Bigger picture:
 * Every check runs before anything is mapped, so a refused read returns nothing of a fact. The reads take no lock and
 * never wait for a decision. They map inside the transaction, because the fact of a version loads lazily. The list
 * reads the versions of a whole page in one query, so a larger page runs no more queries.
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

    private final FactRepository factRepository;
    private final FactVersionRepository factVersionRepository;
    private final FactMapper factMapper;
    private final FactValidator factValidator;
    private final AgentValidator agentValidator;
    private final SortResolver sortResolver;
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
    public FactPublicVersionResponse getValidPublic(UUID organizationId, String key) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.READING_VALID_PUBLIC_FACT);
        // Find the fact of the key within the organization.
        Fact fact = factValidator.ensureFactExists(organizationId, key);
        // Only an approved version that has not ended may be stated as true.
        FactVersion version = factValidator.ensureValidVersion(organizationId, fact.getId());
        // An internal version is refused. An older public one is no substitute, because its text no longer holds.
        factValidator.ensurePublic(version);

        // Show the version with the key of its fact. The source is left out, because it can be internal.
        FactPublicVersionResponse response = factMapper.toPublicVersionResponse(version);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.VALID_PUBLIC_FACT_READ,
                fact.getId(), version.getId(), version.getVersionNumber());
        return response;
    }

    @Override
    public Page<FactListResponse> list(UUID organizationId, User user, FactQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.LISTING_FACTS,
                request.getPage(), request.getAmount());
        // The list also holds texts that may not be stated as true, so an agent is refused, also when it is an ADMIN.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_FACT_LIST);

        // Read the page the administrator asked for, in the fixed order of the list.
        Page<Fact> factPage = factRepository.findByOrganizationId(organizationId, sortResolver.toPageable(request));
        // Read the history of every fact on the page together, so a longer page takes no extra queries.
        Map<UUID, List<FactVersion>> versionsOfEachFact = findVersionsOfEachFact(organizationId, factPage.getContent());
        // Show each fact with its own history, in the order of the page.
        List<FactListResponse> factList = buildFactList(factPage.getContent(), versionsOfEachFact);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.FACTS_LISTED,
                factList.size(), factPage.getTotalElements());
        return new PageImpl<>(factList, factPage.getPageable(), factPage.getTotalElements());
    }

    /**
     * Finds the whole history of each fact, by fact id and highest version number first. Every fact has an entry.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    private Map<UUID, List<FactVersion>> findVersionsOfEachFact(UUID organizationId, List<Fact> facts) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.READING_VERSIONS_OF_FACTS,
                facts.size());
        Map<UUID, List<FactVersion>> versionsOfEachFact = new HashMap<>();
        // Start every fact with an empty history, so a fact without versions is still shown.
        for (Fact fact : facts) {
            versionsOfEachFact.put(fact.getId(), new ArrayList<>());
        }
        // A page without facts has no history to read, so the database is not asked.
        if (facts.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.VERSIONS_OF_FACTS_READ, 0, 0);
            return versionsOfEachFact;
        }

        List<FactVersion> versions = factVersionRepository.findByOrganizationIdAndFactIdIn(organizationId,
                versionsOfEachFact.keySet());
        // The versions of all facts come mixed, newest first. Adding each to its own fact keeps that order.
        for (FactVersion version : versions) {
            versionsOfEachFact.get(version.getFact().getId()).add(version);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.VERSIONS_OF_FACTS_READ,
                facts.size(), versions.size());
        return versionsOfEachFact;
    }

    /**
     * Builds what the administrator sees: each fact with its own history, in the order the facts are given.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    private List<FactListResponse> buildFactList(List<Fact> facts, Map<UUID, List<FactVersion>> versionsOfEachFact) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.BUILDING_FACT_LIST, facts.size());
        List<FactListResponse> factList = new ArrayList<>();
        // Go through the facts in page order, because the histories are not kept in any order of facts.
        for (Fact fact : facts) {
            factList.add(factMapper.toListResponse(fact, versionsOfEachFact.get(fact.getId())));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FactServiceLogConstant.FACT_LIST_BUILT, factList.size());
        return factList;
    }
}
