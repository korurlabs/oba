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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceRequirementControlLink;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRequirementRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceReadinessCalculator;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceRequirementSpecification;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.repository.UserRepository;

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
    private final ComplianceControlRequirementRepository controlRequirementRepository;
    private final UserRepository userRepository;
    private final ComplianceFrameworkMapper frameworkMapper;
    private final SortResolver sortResolver;

    /**
     * The organization's applicability rows and links of a set of requirements, each
     * keyed by requirement ID.
     */
    private record State(Map<UUID, ComplianceApplicability> applicabilities,
                         Map<UUID, List<ComplianceRequirementControlLink>> links) {

        ComplianceApplicability applicabilityOf(UUID requirementId) {
            return applicabilities.get(requirementId);
        }

        List<ComplianceRequirementControlLink> linksOf(UUID requirementId) {
            List<ComplianceRequirementControlLink> requirementLinks = links.get(requirementId);
            if (requirementLinks == null) {
                return List.of();
            }
            return requirementLinks;
        }

        ComplianceRequirementStatus status(UUID requirementId) {
            ComplianceApplicability row = applicabilityOf(requirementId);
            boolean applicable = row == null || row.isApplicable();

            List<ComplianceControlOutcome> outcomes = new ArrayList<>();
            for (ComplianceRequirementControlLink link : linksOf(requirementId)) {
                outcomes.add(link.outcome());
            }
            return ComplianceReadinessCalculator.status(applicable, outcomes);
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
            statuses.add(state.status(requirement.getId()));
        }
        return statuses;
    }

    private List<ComplianceRequirementResponse> toRows(UUID organizationId, List<ComplianceRequirement> requirements) {
        List<ComplianceRequirementResponse> rows = new ArrayList<>();
        if (requirements.isEmpty()) {
            return rows;
        }
        State state = load(organizationId, requirements);
        Map<UUID, User> users = loadDeciders(state);

        for (ComplianceRequirement requirement : requirements) {
            UUID requirementId = requirement.getId();
            ComplianceApplicability row = state.applicabilityOf(requirementId);
            User updatedBy = null;
            if (row != null && row.getUpdatedBy() != null) {
                updatedBy = users.get(row.getUpdatedBy());
            }
            rows.add(frameworkMapper.toRequirementResponse(requirement, row, updatedBy, state.status(requirementId),
                    state.linksOf(requirementId)));
        }
        return rows;
    }

    /**
     * Loads the members who last set an applicability, keyed by user ID. A deleted
     * user is not found and so stays out of the map.
     */
    private Map<UUID, User> loadDeciders(State state) {
        Set<UUID> userIds = new LinkedHashSet<>();
        for (ComplianceApplicability row : state.applicabilities().values()) {
            if (row.getUpdatedBy() != null) {
                userIds.add(row.getUpdatedBy());
            }
        }

        Map<UUID, User> users = new HashMap<>();
        if (userIds.isEmpty()) {
            return users;
        }
        for (User user : userRepository.findAllById(userIds)) {
            users.put(user.getId(), user);
        }
        return users;
    }

    private State load(UUID organizationId, Collection<ComplianceRequirement> requirements) {
        Map<UUID, ComplianceApplicability> applicabilities = new HashMap<>();
        Map<UUID, List<ComplianceRequirementControlLink>> links = new HashMap<>();
        if (requirements.isEmpty()) {
            return new State(applicabilities, links);
        }

        List<UUID> ids = new ArrayList<>();
        for (ComplianceRequirement requirement : requirements) {
            ids.add(requirement.getId());
        }

        for (ComplianceApplicability row : applicabilityRepository.findByOrganizationIdAndRequirementIdIn(
                organizationId, ids)) {
            applicabilities.put(row.getRequirementId(), row);
        }

        // The query orders by control number, and appending keeps that order per requirement.
        for (ComplianceRequirementControlLink link : controlRequirementRepository.findControlLinks(organizationId, ids)) {
            List<ComplianceRequirementControlLink> requirementLinks = links.get(link.requirementId());
            if (requirementLinks == null) {
                requirementLinks = new ArrayList<>();
                links.put(link.requirementId(), requirementLinks);
            }
            requirementLinks.add(link);
        }
        return new State(applicabilities, links);
    }
}
