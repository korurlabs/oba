package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceRequirementSpecification;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Implementation of requirement reads.
 *
 * A list takes a fixed number of queries whatever its size: the requirements
 * (Specification), the organization's applicability rows of those requirements, its
 * links joined with its controls, and the members who decided. No query runs per
 * row. Only the organization's applicability rows and links are read, so another
 * organization's decisions never show.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceRequirementQueryServiceImpl implements ComplianceRequirementQueryService {

    private final ComplianceRequirementRepository requirementRepository;
    private final ComplianceApplicabilityRepository applicabilityRepository;
    private final ComplianceControlRepository controlRepository;
    private final ComplianceFrameworkMapper frameworkMapper;
    private final ComplianceReadinessCalculator readinessCalculator;
    private final SortResolver sortResolver;

    /**
     * The organization's applicability rows and links of a set of requirements, each
     * keyed by requirement ID.
     */
    private record State(Map<UUID, ComplianceApplicability> applicabilities,
                         Map<UUID, List<ComplianceRequirementControlLinkProjection>> links) {

        ComplianceApplicability applicabilityOf(UUID requirementId) {
            return applicabilities.get(requirementId);
        }

        List<ComplianceRequirementControlLinkProjection> linksOf(UUID requirementId) {
            List<ComplianceRequirementControlLinkProjection> requirementLinks = links.get(requirementId);
            if (requirementLinks == null) {
                return List.of();
            }
            return requirementLinks;
        }
    }

    @Override
    public List<ComplianceRequirementResponse> listRequirements(UUID organizationId,
                                                                ComplianceRequirementQueryRequest query) {
        List<ComplianceRequirement> requirements = requirementRepository.findAll(
                ComplianceRequirementSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return toRows(organizationId, requirements);
    }

    @Override
    public ComplianceRequirementResponse toRow(UUID organizationId, ComplianceRequirement requirement) {
        return toRows(organizationId, List.of(requirement)).getFirst();
    }

    @Override
    public List<ComplianceRequirementStatus> deriveStatuses(UUID organizationId,
                                                            Collection<ComplianceRequirement> requirements) {
        State state = load(organizationId, requirements);
        List<ComplianceRequirementStatus> statuses = new ArrayList<>();
        for (ComplianceRequirement requirement : requirements) {
            statuses.add(statusOf(state, requirement.getId()));
        }
        return statuses;
    }

    private List<ComplianceRequirementResponse> toRows(UUID organizationId, List<ComplianceRequirement> requirements) {
        List<ComplianceRequirementResponse> rows = new ArrayList<>();
        if (requirements.isEmpty()) {
            return rows;
        }
        State state = load(organizationId, requirements);

        for (ComplianceRequirement requirement : requirements) {
            UUID requirementId = requirement.getId();
            rows.add(frameworkMapper.toRequirementResponse(requirement, state.applicabilityOf(requirementId),
                    statusOf(state, requirementId), state.linksOf(requirementId)));
        }
        return rows;
    }

    /**
     * Derives the status of one requirement from the organization's applicability
     * row and the outcomes of its linked controls.
     */
    private ComplianceRequirementStatus statusOf(State state, UUID requirementId) {
        ComplianceApplicability row = state.applicabilityOf(requirementId);
        boolean applicable = row == null || row.isApplicable();

        List<ComplianceControlOutcome> outcomes = new ArrayList<>();
        for (ComplianceRequirementControlLinkProjection link : state.linksOf(requirementId)) {
            outcomes.add(link.getOutcome());
        }
        return readinessCalculator.status(applicable, outcomes);
    }

    private State load(UUID organizationId, Collection<ComplianceRequirement> requirements) {
        Map<UUID, ComplianceApplicability> applicabilities = new HashMap<>();
        Map<UUID, List<ComplianceRequirementControlLinkProjection>> links = new HashMap<>();
        if (requirements.isEmpty()) {
            return new State(applicabilities, links);
        }

        List<UUID> ids = new ArrayList<>();
        for (ComplianceRequirement requirement : requirements) {
            ids.add(requirement.getId());
        }

        for (ComplianceApplicability row : applicabilityRepository.findRows(organizationId, ids)) {
            applicabilities.put(row.getRequirement().getId(), row);
        }

        // The query orders by control number, and appending keeps that order per requirement.
        for (ComplianceRequirementControlLinkProjection link : controlRepository.findRequirementLinks(organizationId, ids)) {
            List<ComplianceRequirementControlLinkProjection> requirementLinks = links.get(link.getRequirementId());
            if (requirementLinks == null) {
                requirementLinks = new ArrayList<>();
                links.put(link.getRequirementId(), requirementLinks);
            }
            requirementLinks.add(link);
        }
        return new State(applicabilities, links);
    }
}
