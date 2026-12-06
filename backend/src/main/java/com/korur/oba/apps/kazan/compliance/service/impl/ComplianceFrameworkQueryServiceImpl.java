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
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceFrameworkQueryServiceImpl implements ComplianceFrameworkQueryService {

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
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query          the optional key filter, search and sort
     * @return the matching frameworks
     */
    @Override
    public List<ComplianceFrameworkListResponse> listFrameworks(UUID organizationId,
                                                                ComplianceFrameworkQueryRequest query) {
        // 1. Read the matching frameworks
        List<ComplianceFramework> frameworks = frameworkRepository.findAll(
                ComplianceFrameworkSpecification.filterBy(query), sortResolver.toSort(query));
        List<ComplianceFrameworkListResponse> responses = new ArrayList<>();
        // No framework matches the search, so there is no readiness to compute and we skip the other queries.
        if (frameworks.isEmpty()) {
            return responses;
        }

        // 2. Derive the status of every requirement of those frameworks
        List<UUID> frameworkIds = new ArrayList<>();
        // Collect the framework IDs, so one query reads all their requirements instead of one query per framework.
        for (ComplianceFramework framework : frameworks) {
            frameworkIds.add(framework.getId());
        }
        List<ComplianceRequirement> requirements = requirementRepository.findByFrameworkIdIn(frameworkIds);
        List<ComplianceRequirementStatus> statuses = requirementQueryService.deriveStatuses(organizationId,
                requirements);

        // 3. Group the statuses by framework

        // deriveStatuses returns one status per requirement, in the same order.
        Map<UUID, List<ComplianceRequirementStatus>> statusesByFramework = new HashMap<>();
        // Goal: each framework's readiness counts only its own requirements. We walk the requirements by index,
        // because index i of the requirement list and of the status list belong to the same requirement.
        for (int i = 0; i < requirements.size(); i++) {
            UUID frameworkId = requirements.get(i).getFrameworkId();
            List<ComplianceRequirementStatus> frameworkStatuses = statusesByFramework.get(frameworkId);
            // The first requirement of a framework we meet has no list yet, so we start one and file it in the map.
            if (frameworkStatuses == null) {
                frameworkStatuses = new ArrayList<>();
                statusesByFramework.put(frameworkId, frameworkStatuses);
            }
            frameworkStatuses.add(statuses.get(i));
        }

        // 4. Compute each framework's readiness and map the responses

        // Goal: the Compliance Score page shows one readiness percentage per framework (ISO 27001, NIS2...).
        // We walk every framework in the requested order and build its row for that page.
        for (ComplianceFramework framework : frameworks) {
            // Take the requirement statuses we grouped by framework above.
            List<ComplianceRequirementStatus> frameworkStatuses = statusesByFramework.get(framework.getId());
            // A framework without requirements has no map entry. Use an empty list so it shows 0% instead of failing.
            if (frameworkStatuses == null) {
                frameworkStatuses = new ArrayList<>();
            }
            ComplianceReadinessResponse readiness = readinessCalculator.readiness(frameworkStatuses);
            responses.add(frameworkMapper.toListResponse(framework, readiness));
        }
        return responses;
    }
}
