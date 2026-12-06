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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceFrameworkResponse;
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
     * Lists the frameworks that match the query, each with the organization's readiness.
     *
     * Step 1 - Read the matching frameworks:
     * The frameworks that match the filters are read in the requested order. When none
     * match, an empty list is returned without further queries.
     *
     * Step 2 - Derive the status of every requirement:
     * All requirements of those frameworks are read at once and the organization's status
     * of each is derived in one pass, so the cost does not grow with the number of frameworks.
     *
     * Step 3 - Group the statuses by framework:
     * {@link ComplianceRequirementQueryService#deriveStatuses} returns one status per
     * requirement in the order of the requirements, so index i of both lists belongs
     * together and each status is filed under its requirement's framework.
     *
     * Step 4 - Compute each framework's readiness and map the responses:
     * Each framework's readiness is computed from its statuses, a framework without
     * requirements giving 0, and the responses keep the order of step 1.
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
    public List<ComplianceFrameworkResponse> listFrameworks(UUID organizationId, ComplianceFrameworkQueryRequest query) {
        // 1. Read the matching frameworks
        List<ComplianceFramework> frameworks = frameworkRepository.findAll(
                ComplianceFrameworkSpecification.filterBy(query), sortResolver.toSort(query));
        List<ComplianceFrameworkResponse> responses = new ArrayList<>();
        if (frameworks.isEmpty()) {
            return responses;
        }

        // 2. Derive the status of every requirement of those frameworks
        List<UUID> frameworkIds = new ArrayList<>();
        for (ComplianceFramework framework : frameworks) {
            frameworkIds.add(framework.getId());
        }
        List<ComplianceRequirement> requirements = requirementRepository.findByFramework_IdIn(frameworkIds);
        List<ComplianceRequirementStatus> statuses = requirementQueryService.deriveStatuses(organizationId,
                requirements);

        // 3. Group the statuses by framework

        // deriveStatuses returns one status per requirement, in the same order.
        Map<UUID, List<ComplianceRequirementStatus>> statusesByFramework = new HashMap<>();
        for (int i = 0; i < requirements.size(); i++) {
            UUID frameworkId = requirements.get(i).getFramework().getId();
            List<ComplianceRequirementStatus> frameworkStatuses = statusesByFramework.get(frameworkId);
            if (frameworkStatuses == null) {
                frameworkStatuses = new ArrayList<>();
                statusesByFramework.put(frameworkId, frameworkStatuses);
            }
            frameworkStatuses.add(statuses.get(i));
        }

        // 4. Compute each framework's readiness and map the responses
        for (ComplianceFramework framework : frameworks) {
            List<ComplianceRequirementStatus> frameworkStatuses = statusesByFramework.get(framework.getId());
            if (frameworkStatuses == null) {
                frameworkStatuses = new ArrayList<>();
            }
            ComplianceReadinessResponse readiness = readinessCalculator.readiness(frameworkStatuses);
            responses.add(frameworkMapper.toResponse(framework, readiness));
        }
        return responses;
    }
}
