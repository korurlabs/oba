package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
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
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceFrameworkServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceFrameworkQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceFrameworkListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceReadinessResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceFrameworkRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceFrameworkQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceFrameworkSpecification;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link ComplianceFrameworkQueryService}: lists the frameworks with the
 * organization's readiness for each.
 *
 * Bigger picture:
 * The readiness of each framework is derived over all its requirements for the
 * request's organization on every read, so it is never stale and nothing is stored.
 * The statuses come from {@link ComplianceRequirementQueryService#deriveStatuses} and
 * the percentage from {@link ComplianceReadinessCalculator#readiness}, so the
 * Compliance Score page and the Statement of Applicability always agree.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceFrameworkQueryServiceImpl implements ComplianceFrameworkQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceFrameworkQueryServiceImpl.class);

    // Reads the frameworks that match the filters.
    private final ComplianceFrameworkRepository frameworkRepository;

    // Reads every requirement of the listed frameworks, whatever the filters.
    private final ComplianceRequirementRepository requirementRepository;

    // Derives the organization's status of each requirement.
    private final ComplianceRequirementQueryService requirementQueryService;

    // Maps a framework and its readiness to the response.
    private final ComplianceFrameworkMapper frameworkMapper;

    // Turns the statuses of a framework into its readiness counts and percentage.
    private final ComplianceReadinessCalculator readinessCalculator;

    // Turns the request's sortBy and sortDirection into a whitelisted sort.
    private final SortResolver sortResolver;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    /**
     * Lists the frameworks that match the query, each with the organization's readiness,
     * for the readiness rows of the Compliance Score page.
     *
     * Step 1 - Read the matching frameworks:
     * The frameworks that match {@link ComplianceFrameworkSpecification#filterBy} are read
     * in the order {@link SortResolver#toSort} allows. When none
     * match, an empty list is returned without further queries.
     *
     * Step 2 - Derive the status of every requirement:
     * All requirements of those frameworks are read at once through
     * {@link ComplianceRequirementRepository#findByFrameworkIdIn} and the organization's status
     * of each is derived in one pass, so the cost does not grow with the number of frameworks.
     *
     * Step 3 - Group the statuses by framework:
     * {@link ComplianceRequirementQueryService#deriveStatuses} returns one status per
     * requirement in the order of the requirements, so index i of both lists belongs
     * together and each status is filed under its requirement's framework.
     *
     * Step 4 - Compute each framework's readiness and map the responses:
     * Each framework's readiness is computed from its statuses by
     * {@link ComplianceReadinessCalculator#readiness}, a framework without requirements
     * giving 0, and {@link ComplianceFrameworkMapper#toListResponse} maps each response in
     * the order of step 1.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param query          the optional key filter, search and sort
     * @return the matching frameworks
     */
    @Override
    public List<ComplianceFrameworkListResponse> listFrameworks(UUID organizationId,
                                                                ComplianceFrameworkQueryRequest query) {
        // Record which organization asks for its readiness per framework.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, FRAMEWORKS_LISTING, organizationId);
        // Read the frameworks that match the search, in the requested order.
        List<ComplianceFramework> matchingFrameworks = frameworkRepository.findAll(
                ComplianceFrameworkSpecification.filterBy(query), sortResolver.toSort(query));
        // Read every requirement of those frameworks at once, so the cost does not grow with the frameworks.
        List<ComplianceRequirement> requirementsOfTheFrameworks = findRequirementsOfTheFrameworks(matchingFrameworks);
        // Derive the organization's status of each requirement, one per requirement in the same order.
        List<ComplianceRequirementStatus> requirementStatuses = deriveTheStatusesWhenAFrameworkMatched(organizationId,
                matchingFrameworks, requirementsOfTheFrameworks);
        // Each framework's readiness counts only its own requirements, so the statuses are filed by framework.
        Map<UUID, List<ComplianceRequirementStatus>> statusesOfEachFramework = groupTheStatusesByFramework(
                requirementsOfTheFrameworks, requirementStatuses);
        // Build the readiness row of every framework, in the requested order.
        List<ComplianceFrameworkListResponse> frameworkList = buildFrameworkList(matchingFrameworks,
                statusesOfEachFramework);
        // Record how many frameworks matched, to explain a page that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, FRAMEWORKS_LISTED, organizationId, frameworkList.size());
        return frameworkList;
    }

    /**
     * Purpose:
     * Reads every requirement of the given frameworks in one query.
     *
     * Bigger picture:
     * {@link #listFrameworks} derives the readiness of all frameworks from one batch of
     * requirements; when no framework matched, nothing is read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param matchingFrameworks the frameworks of the list
     * @return their requirements; empty when no framework matched
     */
    private List<ComplianceRequirement> findRequirementsOfTheFrameworks(List<ComplianceFramework> matchingFrameworks) {
        // No framework matches the search, so there is no requirement to read and the query is skipped.
        if (matchingFrameworks.isEmpty()) {
            return new ArrayList<>();
        }
        List<UUID> frameworksToRead = new ArrayList<>();
        // Collect the frameworks, so one query reads all their requirements instead of one query per framework.
        for (ComplianceFramework framework : matchingFrameworks) {
            frameworksToRead.add(framework.getId());
        }
        return requirementRepository.findByFrameworkIdIn(frameworksToRead);
    }

    /**
     * Purpose:
     * Derives the organization's status of each requirement of the listed frameworks.
     *
     * Bigger picture:
     * {@link ComplianceRequirementQueryService#deriveStatuses} reads the organization's
     * decisions and links; when no framework matched, there is no readiness to compute
     * and it is not asked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId              the organization of the request
     * @param matchingFrameworks          the frameworks of the list
     * @param requirementsOfTheFrameworks their requirements
     * @return one status per requirement, in the same order
     */
    private List<ComplianceRequirementStatus> deriveTheStatusesWhenAFrameworkMatched(UUID organizationId,
            List<ComplianceFramework> matchingFrameworks, List<ComplianceRequirement> requirementsOfTheFrameworks) {
        // No framework matches the search, so no status is needed and the lookups are skipped.
        if (matchingFrameworks.isEmpty()) {
            return new ArrayList<>();
        }
        return requirementQueryService.deriveStatuses(organizationId, requirementsOfTheFrameworks);
    }

    /**
     * Purpose:
     * Files each requirement's status under the requirement's framework.
     *
     * Bigger picture:
     * {@link ComplianceRequirementQueryService#deriveStatuses} returns one status per
     * requirement in the order of the requirements, so index i of both lists belongs
     * together.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requirementsOfTheFrameworks the requirements
     * @param requirementStatuses         their statuses, in the same order
     * @return the statuses keyed by framework ID
     */
    private static Map<UUID, List<ComplianceRequirementStatus>> groupTheStatusesByFramework(
            List<ComplianceRequirement> requirementsOfTheFrameworks, List<ComplianceRequirementStatus> requirementStatuses) {
        Map<UUID, List<ComplianceRequirementStatus>> statusesOfEachFramework = new HashMap<>();
        // Goal: each framework's readiness counts only its own requirements. We walk the requirements by index,
        // because index i of the requirement list and of the status list belong to the same requirement.
        for (int i = 0; i < requirementsOfTheFrameworks.size(); i++) {
            UUID frameworkId = requirementsOfTheFrameworks.get(i).getFrameworkId();
            List<ComplianceRequirementStatus> frameworkStatuses = statusesOfEachFramework.get(frameworkId);
            // The first requirement of a framework we meet has no list yet, so we start one and file it in the map.
            if (frameworkStatuses == null) {
                frameworkStatuses = new ArrayList<>();
                statusesOfEachFramework.put(frameworkId, frameworkStatuses);
            }
            frameworkStatuses.add(requirementStatuses.get(i));
        }
        return statusesOfEachFramework;
    }

    /**
     * Purpose:
     * Builds the readiness row of every framework, in the requested order.
     *
     * Bigger picture:
     * The Compliance Score page shows one readiness percentage per framework, computed
     * by {@link ComplianceReadinessCalculator#readiness}; a framework without
     * requirements shows 0.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param matchingFrameworks      the frameworks, in the requested order
     * @param statusesOfEachFramework the statuses keyed by framework ID
     * @return one row per framework, in the same order
     */
    private List<ComplianceFrameworkListResponse> buildFrameworkList(List<ComplianceFramework> matchingFrameworks,
            Map<UUID, List<ComplianceRequirementStatus>> statusesOfEachFramework) {
        List<ComplianceFrameworkListResponse> frameworkList = new ArrayList<>();
        // Goal: the Compliance Score page shows one readiness percentage per framework (ISO 27001, NIS2...).
        // We walk every framework in the requested order and build its row for that page.
        for (ComplianceFramework framework : matchingFrameworks) {
            List<ComplianceRequirementStatus> frameworkStatuses = statusesOfEachFramework.get(framework.getId());
            // A framework without requirements has no map entry. Use an empty list so it shows 0% instead of failing.
            if (frameworkStatuses == null) {
                frameworkStatuses = new ArrayList<>();
            }
            ComplianceReadinessResponse readiness = readinessCalculator.readiness(frameworkStatuses);
            frameworkList.add(frameworkMapper.toListResponse(framework, readiness));
        }
        return frameworkList;
    }
}
