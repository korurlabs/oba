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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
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
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ComplianceRequirementQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private ComplianceRequirementRepository requirementRepository;

    @Mock
    private ComplianceApplicabilityRepository applicabilityRepository;

    @Mock
    private ComplianceControlRepository controlRepository;

    @Mock
    private ComplianceFrameworkMapper frameworkMapper;

    @Mock
    private SortResolver sortResolver;

    private ComplianceRequirementQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        // The real calculator, so the statuses checked here are the production rules.
        service = new ComplianceRequirementQueryServiceImpl(requirementRepository, applicabilityRepository,
                controlRepository, frameworkMapper, new ComplianceReadinessCalculator(), sortResolver);
    }

    @Test
    void deriveStatuses_combinesApplicabilityAndLinkedOutcomesInRequestOrder() {
        ComplianceRequirement undecided = requirement();
        ComplianceRequirement excluded = requirement();
        ComplianceRequirement passed = requirement();
        ComplianceRequirement mixed = requirement();
        List<ComplianceRequirement> requirements = List.of(undecided, excluded, passed, mixed);
        when(applicabilityRepository.findRows(eq(organizationId), anyCollection()))
                .thenReturn(List.of(applicability(excluded, false, null)));
        // Built before the stubbing below, since each link is a stubbed mock itself.
        List<ComplianceRequirementControlLinkProjection> links = List.of(
                link(passed, ComplianceControlOutcome.PASS),
                link(mixed, ComplianceControlOutcome.PASS),
                link(mixed, ComplianceControlOutcome.PARTIAL));
        when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(links);

        assertThat(service.deriveStatuses(organizationId, requirements)).containsExactly(
                ComplianceRequirementStatus.NOT_IMPLEMENTED,
                ComplianceRequirementStatus.NOT_APPLICABLE,
                ComplianceRequirementStatus.IMPLEMENTED,
                ComplianceRequirementStatus.PARTIALLY_IMPLEMENTED);
    }

    @Test
    void toRow_passesTheRowAndTheLinksToTheMapper() {
        ComplianceRequirement requirement = requirement();
        User decider = User.builder().id(UUID.randomUUID()).build();
        ComplianceApplicability row = applicability(requirement, false, decider);
        ComplianceRequirementControlLinkProjection link = link(requirement, ComplianceControlOutcome.FAIL);
        ComplianceRequirementResponse response = mock(ComplianceRequirementResponse.class);
        when(applicabilityRepository.findRows(eq(organizationId), anyCollection())).thenReturn(List.of(row));
        when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(List.of(link));
        when(frameworkMapper.toRequirementResponse(requirement, row, ComplianceRequirementStatus.NOT_APPLICABLE,
                List.of(link))).thenReturn(response);

        assertThat(service.toRow(organizationId, requirement)).isSameAs(response);
    }

    @Test
    void toRow_noRowAndNoLinks_isNotImplemented() {
        ComplianceRequirement requirement = requirement();
        when(applicabilityRepository.findRows(eq(organizationId), anyCollection())).thenReturn(List.of());
        when(controlRepository.findRequirementLinks(eq(organizationId), anyCollection())).thenReturn(List.of());

        service.toRow(organizationId, requirement);

        verify(frameworkMapper).toRequirementResponse(requirement, null, ComplianceRequirementStatus.NOT_IMPLEMENTED,
                List.of());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listRequirements_noMatch_skipsTheOrganizationQueries() {
        ComplianceRequirementQueryRequest query = new ComplianceRequirementQueryRequest();
        when(sortResolver.toSort(query)).thenReturn(Sort.unsorted());
        when(requirementRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertThat(service.listRequirements(organizationId, query)).isEmpty();

        verify(applicabilityRepository, never()).findRows(any(), anyCollection());
        verify(controlRepository, never()).findRequirementLinks(any(), anyCollection());
    }

    private static ComplianceRequirement requirement() {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).build();
    }

    private ComplianceApplicability applicability(ComplianceRequirement requirement, boolean applicable,
                                                  User updatedBy) {
        return ComplianceApplicability.builder().organizationId(organizationId).requirement(requirement)
                .applicable(applicable).justification("No premises").updatedBy(updatedBy).build();
    }

    private static ComplianceRequirementControlLinkProjection link(ComplianceRequirement requirement,
                                                                   ComplianceControlOutcome outcome) {
        ComplianceRequirementControlLinkProjection link = mock(ComplianceRequirementControlLinkProjection.class);
        when(link.getRequirementId()).thenReturn(requirement.getId());
        when(link.getOutcome()).thenReturn(outcome);
        return link;
    }
}
