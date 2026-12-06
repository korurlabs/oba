package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkGrouper;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskLevelCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The asset reads: a list reads the risks and the controls of all its assets in one
 * query each and gives every asset its own links in its order, the level of each risk
 * and its criticality, which is null while a level is unset.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceAssetQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private ComplianceAssetRepository assetRepository;

    @Mock
    private ComplianceRiskRepository riskRepository;

    @Mock
    private ComplianceControlRepository controlRepository;

    private ComplianceAssetQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceAssetQueryServiceImpl(assetRepository, riskRepository, controlRepository,
                Mappers.getMapper(ComplianceAssetMapper.class), new ComplianceAssetCriticalityCalculator(),
                new ComplianceRiskLevelCalculator(), new ComplianceLinkGrouper(),
                new SortResolver(new LoggingService()));
    }

    private static ComplianceRiskAssetLinkProjection riskLink(UUID assetId, String riskKey, int score) {
        ComplianceRiskAssetLinkProjection link = mock(ComplianceRiskAssetLinkProjection.class);
        when(link.getAssetId()).thenReturn(assetId);
        when(link.getRiskKey()).thenReturn(riskKey);
        when(link.getRiskScore()).thenReturn(score);
        return link;
    }

    private static ComplianceControlLinkProjection controlLink(UUID assetId, String controlKey) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getOwnerId()).thenReturn(assetId);
        when(link.getControlKey()).thenReturn(controlKey);
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        return link;
    }

    @SuppressWarnings("unchecked")
    @Test
    void listAssets_eachAssetGetsItsOwnLinksAndCriticality() {
        ComplianceAsset rated = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-01")
                .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.HIGH)
                .availability(ComplianceAssetLevel.LOW).build();
        ComplianceAsset unrated = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-02").build();
        when(assetRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(rated, unrated));
        List<ComplianceRiskAssetLinkProjection> riskLinks = List.of(riskLink(rated.getId(), "KRSK-01", 20),
                riskLink(rated.getId(), "KRSK-02", 3));
        List<ComplianceControlLinkProjection> controlLinks = List.of(controlLink(unrated.getId(), "KCTL-05"));
        when(riskRepository.findAssetLinksByAssetIds(organizationId, List.of(rated.getId(), unrated.getId())))
                .thenReturn(riskLinks);
        when(controlRepository.findAssetLinksByAssetIds(organizationId, List.of(rated.getId(), unrated.getId())))
                .thenReturn(controlLinks);

        List<ComplianceAssetResponse> responses = service.listAssets(organizationId, new ComplianceAssetQueryRequest());

        assertThat(responses).hasSize(2);
        assertThat(responses.get(0).criticality()).isEqualTo(ComplianceAssetLevel.HIGH);
        assertThat(responses.get(0).risks())
                .extracting(ComplianceRiskSummaryResponse::key, ComplianceRiskSummaryResponse::level)
                .containsExactly(tuple("KRSK-01", ComplianceRiskLevel.CRITICAL),
                        tuple("KRSK-02", ComplianceRiskLevel.LOW));
        assertThat(responses.get(0).controls()).isEmpty();
        assertThat(responses.get(1).criticality()).isNull();
        assertThat(responses.get(1).risks()).isEmpty();
        assertThat(responses.get(1).controls()).extracting(ComplianceRequirementControlResponse::key)
                .containsExactly("KCTL-05");
    }

    @SuppressWarnings("unchecked")
    @Test
    void listAssets_noAssets_readsNoLinks() {
        when(assetRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertThat(service.listAssets(organizationId, new ComplianceAssetQueryRequest())).isEmpty();

        verify(riskRepository, never()).findAssetLinksByAssetIds(any(), anyCollection());
        verify(controlRepository, never()).findAssetLinksByAssetIds(any(), anyCollection());
    }

    @Test
    void toResponse_oneAsset_buildsItsResponse() {
        ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-03").build();

        ComplianceAssetResponse response = service.toResponse(organizationId, asset);

        assertThat(response.id()).isEqualTo(asset.getId());
        assertThat(response.key()).isEqualTo("AST-03");
        assertThat(response.risks()).isEmpty();
    }
}
