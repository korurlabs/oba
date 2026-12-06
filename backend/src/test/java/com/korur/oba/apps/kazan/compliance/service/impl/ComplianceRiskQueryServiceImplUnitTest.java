package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskVulnerabilityResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilityStatus;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The risk reads: a list reads each link type in one query for all its risks and
 * gives every risk its own links, its level, and the controls derived from its
 * requirements; the vulnerability domain reads risk IDs and summaries from here.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRiskQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private ComplianceRiskRepository riskRepository;

    @Mock
    private ComplianceControlRepository controlRepository;

    private ComplianceRiskQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceRiskQueryServiceImpl(riskRepository, controlRepository,
                Mappers.getMapper(ComplianceRiskMapper.class), Mappers.getMapper(ComplianceAssetMapper.class),
                new ComplianceRiskLevelCalculator(), new ComplianceAssetCriticalityCalculator(),
                new ComplianceLinkGrouper(), new SortResolver(new LoggingService()));
    }

    private static ComplianceRiskVulnerabilityLinkProjection vulnerabilityLink(UUID riskId, String riskKey,
                                                                               UUID vulnerabilityId, int score) {
        ComplianceRiskVulnerabilityLinkProjection link = mock(ComplianceRiskVulnerabilityLinkProjection.class);
        lenient().when(link.getRiskId()).thenReturn(riskId);
        lenient().when(link.getRiskKey()).thenReturn(riskKey);
        lenient().when(link.getRiskScore()).thenReturn(score);
        lenient().when(link.getVulnerabilityId()).thenReturn(vulnerabilityId);
        lenient().when(link.getVulnerabilityKey()).thenReturn("KVE-01");
        lenient().when(link.getImpactScore()).thenReturn(new BigDecimal("9.1"));
        lenient().when(link.getStatus()).thenReturn(VulnerabilityStatus.OPEN);
        return link;
    }

    @Nested
    class ListRisks {

        @SuppressWarnings("unchecked")
        @Test
        void eachRiskGetsItsOwnLinksLevelAndDerivedControls() {
            ComplianceRisk linked = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-01").score(16).build();
            ComplianceRisk bare = ComplianceRisk.builder().id(UUID.randomUUID()).key("KRSK-02").score(2).build();
            List<UUID> riskIds = List.of(linked.getId(), bare.getId());
            UUID requirementId = UUID.randomUUID();
            UUID vulnerabilityId = UUID.randomUUID();

            ComplianceRiskAssetLinkProjection assetLink = mock(ComplianceRiskAssetLinkProjection.class);
            when(assetLink.getRiskId()).thenReturn(linked.getId());
            when(assetLink.getAssetKey()).thenReturn("AST-01");
            when(assetLink.getConfidentiality()).thenReturn(ComplianceAssetLevel.MEDIUM);
            when(assetLink.getIntegrity()).thenReturn(ComplianceAssetLevel.MEDIUM);
            when(assetLink.getAvailability()).thenReturn(ComplianceAssetLevel.LOW);
            ComplianceRiskRequirementLinkProjection requirementLink = mock(ComplianceRiskRequirementLinkProjection.class);
            when(requirementLink.getRiskId()).thenReturn(linked.getId());
            when(requirementLink.getRequirementId()).thenReturn(requirementId);
            when(requirementLink.getCode()).thenReturn("A.5.9");
            ComplianceRequirementControlLinkProjection controlLink =
                    mock(ComplianceRequirementControlLinkProjection.class);
            when(controlLink.getRequirementId()).thenReturn(requirementId);
            when(controlLink.getControlId()).thenReturn(UUID.randomUUID());
            when(controlLink.getControlKey()).thenReturn("KCTL-07");
            when(controlLink.getOutcome()).thenReturn(ComplianceControlOutcome.PARTIAL);

            when(riskRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(linked, bare));
            when(riskRepository.findAssetLinksByRiskIds(organizationId, riskIds)).thenReturn(List.of(assetLink));
            when(riskRepository.findRequirementLinksByRiskIds(organizationId, riskIds))
                    .thenReturn(List.of(requirementLink));
            when(controlRepository.findRequirementLinks(organizationId, Set.of(requirementId)))
                    .thenReturn(List.of(controlLink));
            List<ComplianceRiskVulnerabilityLinkProjection> vulnerabilityLinks =
                    List.of(vulnerabilityLink(linked.getId(), "KRSK-01", vulnerabilityId, 16));
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, riskIds))
                    .thenReturn(vulnerabilityLinks);

            List<ComplianceRiskResponse> responses = service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            ComplianceRiskResponse first = responses.get(0);
            assertThat(first.level()).isEqualTo(ComplianceRiskLevel.CRITICAL);
            assertThat(first.assets()).extracting(ComplianceAssetSummaryResponse::key,
                    ComplianceAssetSummaryResponse::criticality).containsExactly(
                    tuple("AST-01", ComplianceAssetLevel.MEDIUM));
            assertThat(first.requirements()).extracting(ComplianceControlRequirementResponse::code)
                    .containsExactly("A.5.9");
            assertThat(first.controls()).extracting(ComplianceRequirementControlResponse::key)
                    .containsExactly("KCTL-07");
            assertThat(first.vulnerabilities()).extracting(ComplianceRiskVulnerabilityResponse::id)
                    .containsExactly(vulnerabilityId);
            ComplianceRiskResponse second = responses.get(1);
            assertThat(second.level()).isEqualTo(ComplianceRiskLevel.LOW);
            assertThat(second.assets()).isEmpty();
            assertThat(second.requirements()).isEmpty();
            assertThat(second.controls()).isEmpty();
            assertThat(second.vulnerabilities()).isEmpty();
        }

        @SuppressWarnings("unchecked")
        @Test
        void noRequirementLinks_readsNoControls() {
            ComplianceRisk risk = ComplianceRisk.builder().id(UUID.randomUUID()).score(5).build();
            when(riskRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(risk));

            service.listRisks(organizationId, new ComplianceRiskQueryRequest());

            verify(controlRepository, never()).findRequirementLinks(any(), anyCollection());
        }

        @SuppressWarnings("unchecked")
        @Test
        void noRisks_readsNoLinks() {
            when(riskRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

            assertThat(service.listRisks(organizationId, new ComplianceRiskQueryRequest())).isEmpty();

            verify(riskRepository, never()).findAssetLinksByRiskIds(any(), anyCollection());
        }
    }

    @Nested
    class VulnerabilityReads {

        @Test
        void getVulnerabilityIds_returnsTheIdsLinkedToTheRisk() {
            UUID riskId = UUID.randomUUID();
            UUID vulnerabilityId = UUID.randomUUID();
            List<ComplianceRiskVulnerabilityLinkProjection> links =
                    List.of(vulnerabilityLink(riskId, "KRSK-01", vulnerabilityId, 4));
            when(riskRepository.findVulnerabilityLinksByRiskIds(organizationId, List.of(riskId))).thenReturn(links);

            assertThat(service.getVulnerabilityIds(organizationId, riskId)).containsExactly(vulnerabilityId);
        }

        @Test
        void getRisksByVulnerabilityIds_groupsTheSummariesByVulnerability() {
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            List<UUID> ids = List.of(first, second);
            List<ComplianceRiskVulnerabilityLinkProjection> links = List.of(
                    vulnerabilityLink(UUID.randomUUID(), "KRSK-01", first, 20),
                    vulnerabilityLink(UUID.randomUUID(), "KRSK-02", first, 7));
            when(riskRepository.findVulnerabilityLinksByVulnerabilityIds(organizationId, ids)).thenReturn(links);

            Map<UUID, List<ComplianceRiskSummaryResponse>> risks = service.getRisksByVulnerabilityIds(organizationId,
                    ids);

            assertThat(risks.get(first)).extracting(ComplianceRiskSummaryResponse::key,
                    ComplianceRiskSummaryResponse::level).containsExactly(
                    tuple("KRSK-01", ComplianceRiskLevel.CRITICAL),
                    tuple("KRSK-02", ComplianceRiskLevel.MEDIUM));
            assertThat(risks).doesNotContainKey(second);
        }

        @Test
        void getRisksByVulnerabilityIds_noIds_readsNothing() {
            assertThat(service.getRisksByVulnerabilityIds(organizationId, List.of())).isEmpty();

            verify(riskRepository, never()).findVulnerabilityLinksByVulnerabilityIds(any(), anyCollection());
        }
    }
}
