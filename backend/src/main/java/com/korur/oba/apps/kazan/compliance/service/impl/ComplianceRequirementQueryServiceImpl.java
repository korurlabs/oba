package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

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
     * The organization's applicability rows and links of a set of requirements.
     */
    private record State(Map<UUID, ComplianceApplicability> applicabilities,
                         Map<UUID, List<ComplianceRequirementControlLink>> links) {

        boolean applicable(UUID requirementId) {
            ComplianceApplicability row = applicabilities.get(requirementId);
            return row == null || row.isApplicable();
        }

        List<ComplianceRequirementControlLink> linksOf(UUID requirementId) {
            return links.getOrDefault(requirementId, List.of());
        }

        ComplianceRequirementStatus status(UUID requirementId) {
            List<ComplianceControlOutcome> outcomes = linksOf(requirementId).stream()
                    .map(ComplianceRequirementControlLink::outcome)
                    .toList();
            return ComplianceReadinessCalculator.status(applicable(requirementId), outcomes);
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
        return requirements.stream().map(requirement -> state.status(requirement.getId())).toList();
    }

    private List<ComplianceRequirementResponse> toRows(UUID organizationId, List<ComplianceRequirement> requirements) {
        if (requirements.isEmpty()) {
            return List.of();
        }
        State state = load(organizationId, requirements);
        List<UUID> userIds = state.applicabilities().values().stream()
                .map(ComplianceApplicability::getUpdatedBy)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, User> users = userIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(userIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));
        return requirements.stream()
                .map(requirement -> {
                    ComplianceApplicability row = state.applicabilities().get(requirement.getId());
                    User updatedBy = row == null || row.getUpdatedBy() == null ? null : users.get(row.getUpdatedBy());
                    return frameworkMapper.toRequirementResponse(requirement, row, updatedBy,
                            state.status(requirement.getId()), state.linksOf(requirement.getId()));
                })
                .toList();
    }

    private State load(UUID organizationId, Collection<ComplianceRequirement> requirements) {
        if (requirements.isEmpty()) {
            return new State(Map.of(), Map.of());
        }
        List<UUID> ids = requirements.stream().map(ComplianceRequirement::getId).toList();
        Map<UUID, ComplianceApplicability> applicabilities = applicabilityRepository
                .findByOrganizationIdAndRequirementIdIn(organizationId, ids).stream()
                .collect(Collectors.toMap(ComplianceApplicability::getRequirementId, Function.identity()));
        // groupingBy keeps the query's control order within each requirement.
        Map<UUID, List<ComplianceRequirementControlLink>> links = controlRequirementRepository
                .findControlLinks(organizationId, ids).stream()
                .collect(Collectors.groupingBy(ComplianceRequirementControlLink::requirementId));
        return new State(applicabilities, links);
    }
}
