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
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceFrameworkRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceFrameworkQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceReadinessCalculator;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceFrameworkSpecification;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Implementation of framework reads. The readiness of each framework is derived
 * over all its requirements for the request's organization on every read.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceFrameworkQueryServiceImpl implements ComplianceFrameworkQueryService {

    private final ComplianceFrameworkRepository frameworkRepository;
    private final ComplianceRequirementRepository requirementRepository;
    private final ComplianceRequirementQueryService requirementQueryService;
    private final ComplianceFrameworkMapper frameworkMapper;
    private final SortResolver sortResolver;

    @Override
    public List<ComplianceFrameworkResponse> listFrameworks(UUID organizationId, ComplianceFrameworkQueryRequest query) {
        List<ComplianceFramework> frameworks = frameworkRepository.findAll(
                ComplianceFrameworkSpecification.filterBy(query), sortResolver.toSort(query));
        if (frameworks.isEmpty()) {
            return List.of();
        }
        List<ComplianceRequirement> requirements = requirementRepository.findByFrameworkIdIn(
                frameworks.stream().map(ComplianceFramework::getId).toList());
        List<ComplianceRequirementStatus> statuses = requirementQueryService.deriveStatuses(organizationId,
                requirements);

        Map<UUID, List<ComplianceRequirementStatus>> statusesByFramework = new HashMap<>();
        for (int i = 0; i < requirements.size(); i++) {
            statusesByFramework.computeIfAbsent(requirements.get(i).getFramework().getId(), id -> new ArrayList<>())
                    .add(statuses.get(i));
        }
        return frameworks.stream()
                .map(framework -> frameworkMapper.toResponse(framework, ComplianceReadinessCalculator.readiness(
                        statusesByFramework.getOrDefault(framework.getId(), List.of()))))
                .toList();
    }
}
