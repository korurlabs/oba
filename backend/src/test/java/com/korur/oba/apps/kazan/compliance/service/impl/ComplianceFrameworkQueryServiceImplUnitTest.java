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

/**
 * Purpose:
 * Pins how {@link ComplianceFrameworkQueryServiceImpl} lists frameworks with the
 * readiness of each.
 *
 * Bigger picture:
 * The framework list is the entry to compliance readiness. Requirements of all listed
 * frameworks load in one query and their statuses are grouped per framework, so each
 * framework shows its own readiness, and an empty list loads nothing more.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceFrameworkQueryServiceImplUnitTest {

    // The organization whose readiness is listed.
    private final UUID organizationId = UUID.randomUUID();

    // A query without filters, so the stubbed repository decides what is listed.
    private final ComplianceFrameworkQueryRequest query = new ComplianceFrameworkQueryRequest();

    // Supplies the frameworks the list returns.
    @Mock
    private ComplianceFrameworkRepository frameworkRepository;

    // Supplies the requirements of the listed frameworks.
    @Mock
    private ComplianceRequirementRepository requirementRepository;

    // Derives the status of each requirement for the organization.
    @Mock
    private ComplianceRequirementQueryService requirementQueryService;

    // Verified to receive each framework with its computed readiness.
    @Mock
    private ComplianceFrameworkMapper frameworkMapper;

    // Turns the query into a sort; stubbed to unsorted.
    @Mock
    private SortResolver sortResolver;

    // Built by hand so the real readiness calculator can be passed in.
    private ComplianceFrameworkQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with mocks and the real readiness calculator, and stubs the sort.
     *
     * Bigger picture:
     * Only the readiness arithmetic runs for real; every data source is a mock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        // The real calculator, so the readiness checked here is the production arithmetic.
        service = new ComplianceFrameworkQueryServiceImpl(frameworkRepository, requirementRepository,
                requirementQueryService, frameworkMapper, new ComplianceReadinessCalculator(), sortResolver);
        when(sortResolver.toSort(query)).thenReturn(Sort.unsorted());
    }

    /**
     * Purpose:
     * Checks that no framework yields an empty list and no requirement query.
     *
     * Bigger picture:
     * An organization filter that matches nothing must not cost a second query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    @SuppressWarnings("unchecked")
    void noFramework_returnsEmptyWithoutLoadingRequirements() {
        when(frameworkRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertThat(service.listFrameworks(organizationId, query)).isEmpty();

        verify(requirementRepository, never()).findByFrameworkIdIn(anyCollection());
    }

    /**
     * Purpose:
     * Checks that requirement statuses are grouped per framework into that framework's
     * readiness, including a framework without requirements.
     *
     * Bigger picture:
     * One control can count for several frameworks, so each framework's readiness must be
     * computed only from its own requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    @SuppressWarnings("unchecked")
    void statuses_areGroupedPerFrameworkIntoItsReadiness() {
        ComplianceFramework iso = framework();
        ComplianceFramework other = framework();
        ComplianceFramework empty = framework();
        List<ComplianceRequirement> requirements = List.of(requirement(iso), requirement(iso), requirement(other));
        when(frameworkRepository.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(iso, other, empty));
        when(requirementRepository.findByFrameworkIdIn(List.of(iso.getId(), other.getId(), empty.getId())))
                .thenReturn(requirements);
        when(requirementQueryService.deriveStatuses(organizationId, requirements)).thenReturn(List.of(
                ComplianceRequirementStatus.IMPLEMENTED, ComplianceRequirementStatus.NOT_IMPLEMENTED,
                ComplianceRequirementStatus.NOT_APPLICABLE));

        service.listFrameworks(organizationId, query);

        verify(frameworkMapper).toListResponse(iso, new ComplianceReadinessResponse(2, 2, 0, 1, 0, 1, 50));
        verify(frameworkMapper).toListResponse(other, new ComplianceReadinessResponse(1, 0, 1, 0, 0, 0, 0));
        verify(frameworkMapper).toListResponse(empty, new ComplianceReadinessResponse(0, 0, 0, 0, 0, 0, 0));
    }

    /**
     * Purpose:
     * Builds a framework with a random id.
     *
     * Bigger picture:
     * The grouping works on framework ids only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return a framework with only an id
     */
    private static ComplianceFramework framework() {
        return ComplianceFramework.builder().id(UUID.randomUUID()).build();
    }

    /**
     * Purpose:
     * Builds a requirement of the given framework.
     *
     * Bigger picture:
     * Ties a requirement to its framework, which is what the grouping reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param framework the framework the requirement belongs to
     * @return a requirement with an id and its framework
     */
    private static ComplianceRequirement requirement(ComplianceFramework framework) {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(framework.getId()).build();
    }
}
