package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceFrameworkQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceReadinessResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceReadinessCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceFrameworkRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.dojo.dto.SortResolver;

@ExtendWith(MockitoExtension.class)
class ComplianceFrameworkQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final ComplianceFrameworkQueryRequest query = new ComplianceFrameworkQueryRequest();

    @Mock
    private ComplianceFrameworkRepository frameworkRepository;

    @Mock
    private ComplianceRequirementRepository requirementRepository;

    @Mock
    private ComplianceRequirementQueryService requirementQueryService;

    @Mock
    private ComplianceFrameworkMapper frameworkMapper;

    @Mock
    private SortResolver sortResolver;

    private ComplianceFrameworkQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        // The real calculator, so the readiness checked here is the production arithmetic.
        service = new ComplianceFrameworkQueryServiceImpl(frameworkRepository, requirementRepository,
                requirementQueryService, frameworkMapper, new ComplianceReadinessCalculator(), sortResolver);
        when(sortResolver.toSort(query)).thenReturn(Sort.unsorted());
    }

    @Test
    @SuppressWarnings("unchecked")
    void noFramework_returnsEmptyWithoutLoadingRequirements() {
        when(frameworkRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertThat(service.listFrameworks(organizationId, query)).isEmpty();

        verify(requirementRepository, never()).findByFramework_IdIn(anyCollection());
    }

    @Test
    @SuppressWarnings("unchecked")
    void statuses_areGroupedPerFrameworkIntoItsReadiness() {
        ComplianceFramework iso = framework();
        ComplianceFramework other = framework();
        ComplianceFramework empty = framework();
        List<ComplianceRequirement> requirements = List.of(requirement(iso), requirement(iso), requirement(other));
        when(frameworkRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(iso, other, empty));
        when(requirementRepository.findByFramework_IdIn(List.of(iso.getId(), other.getId(), empty.getId())))
                .thenReturn(requirements);
        when(requirementQueryService.deriveStatuses(organizationId, requirements)).thenReturn(List.of(
                ComplianceRequirementStatus.IMPLEMENTED, ComplianceRequirementStatus.NOT_IMPLEMENTED,
                ComplianceRequirementStatus.NOT_APPLICABLE));

        service.listFrameworks(organizationId, query);

        verify(frameworkMapper).toResponse(iso, new ComplianceReadinessResponse(2, 2, 0, 1, 0, 1, 50));
        verify(frameworkMapper).toResponse(other, new ComplianceReadinessResponse(1, 0, 1, 0, 0, 0, 0));
        verify(frameworkMapper).toResponse(empty, new ComplianceReadinessResponse(0, 0, 0, 0, 0, 0, 0));
    }

    private static ComplianceFramework framework() {
        return ComplianceFramework.builder().id(UUID.randomUUID()).build();
    }

    private static ComplianceRequirement requirement(ComplianceFramework framework) {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).framework(framework).build();
    }
}
