package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
import com.korur.oba.dojo.logging.service.LoggingService;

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

    // Receives the service's log lines; nothing is asserted on it.
    @Mock
    private LoggingService loggingService;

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
                requirementQueryService, frameworkMapper, new ComplianceReadinessCalculator(), sortResolver,
                loggingService);
        when(sortResolver.toSort(query)).thenReturn(Sort.unsorted());
    }

    @Nested
    @DisplayName("Listing the frameworks with the readiness of each")
    class ListFrameworks {

        @Test
        @DisplayName("When no framework matches, the list is empty and no requirements are loaded")
        @SuppressWarnings("unchecked")
        void noFramework_isListedEmptyWithoutLoadingRequirements() {
            // Arrange
            // The query matches no framework.
            when(frameworkRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            // Act: the user opens the framework list.
            List<?> frameworkList = service.listFrameworks(organizationId, query);

            // Assert: nothing is listed and the requirements query never ran.
            assertThat(frameworkList).isEmpty();
            verify(requirementRepository, never()).findByFrameworkIdIn(anyCollection());
        }

        @Test
        @DisplayName("Each framework's readiness is computed from its own requirements only, and a framework without requirements shows zero")
        @SuppressWarnings("unchecked")
        void statuses_areGroupedPerFrameworkIntoItsOwnReadiness() {
            // Arrange
            // Three frameworks are listed: two requirements in the first, one in the second, none in the third.
            ComplianceFramework iso = aFramework();
            ComplianceFramework otherFramework = aFramework();
            ComplianceFramework emptyFramework = aFramework();
            List<ComplianceRequirement> requirements = List.of(aRequirementOf(iso), aRequirementOf(iso),
                    aRequirementOf(otherFramework));
            when(frameworkRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(iso, otherFramework, emptyFramework));
            when(requirementRepository.findByFrameworkIdIn(List.of(iso.getId(), otherFramework.getId(), emptyFramework.getId())))
                    .thenReturn(requirements);
            // The requirements are implemented, not implemented and not applicable, in that order.
            when(requirementQueryService.deriveStatuses(organizationId, requirements)).thenReturn(List.of(
                    ComplianceRequirementStatus.IMPLEMENTED, ComplianceRequirementStatus.NOT_IMPLEMENTED,
                    ComplianceRequirementStatus.NOT_APPLICABLE));

            // Act: the user opens the framework list.
            service.listFrameworks(organizationId, query);

            // Assert: each framework is mapped with the readiness of its own requirements.
            verify(frameworkMapper).toListResponse(iso, new ComplianceReadinessResponse(2, 2, 0, 1, 0, 1, 50));
            verify(frameworkMapper).toListResponse(otherFramework, new ComplianceReadinessResponse(1, 0, 1, 0, 0, 0, 0));
            verify(frameworkMapper).toListResponse(emptyFramework, new ComplianceReadinessResponse(0, 0, 0, 0, 0, 0, 0));
        }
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
    private static ComplianceFramework aFramework() {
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
    private static ComplianceRequirement aRequirementOf(ComplianceFramework framework) {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(framework.getId()).build();
    }
}
