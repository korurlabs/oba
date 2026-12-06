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
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins the asset reads: a list reads the risks and the controls of all its assets in one query each, gives every asset
 * its own links in their order with the level of each risk, and derives the criticality, which is none while a rating
 * is unset.
 *
 * Bigger picture:
 * The asset register is read on every visit to the compliance screens, so it must not query once per asset, and the
 * levels are derived on read so a changed rating shows at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceAssetQueryServiceImplUnitTest {

    // The organization whose assets every test lists.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the filtered and sorted assets.
    @Mock
    private ComplianceAssetRepository assetRepository;

    // Answers the risk links of the listed assets.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Answers the control links of the listed assets.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Answers the last editors of the listed assets.
    @Mock
    private UserQueryService userQueryService;

    // The service under test, with the real mapper, calculators, grouper and sort resolver.
    private ComplianceAssetQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with mocked repositories and the real mapper, calculators, link grouper and sort resolver.
     *
     * Bigger picture:
     * Only the database is mocked, so the test pins the grouping and the derived levels the client actually gets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceAssetQueryServiceImpl(assetRepository, riskRepository, controlRepository,
                Mappers.getMapper(ComplianceAssetMapper.class), new ComplianceAssetCriticalityCalculator(),
                new ComplianceRiskLevelCalculator(), new ComplianceLinkGrouper(),
                new ComplianceUserLookup(userQueryService), new SortResolver(new LoggingService()));
    }

    /**
     * Purpose:
     * Mocks one row of the risk to asset join with the risk key and score.
     *
     * Bigger picture:
     * The service reads links as projections, so a mock stands in for the query row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param assetId ID of the asset the risk names
     * @param riskKey key of the risk
     * @param score risk score, likelihood times impact
     * @return the mocked link row
     */
    private static ComplianceRiskAssetLinkProjection riskLink(UUID assetId, String riskKey, int score) {
        ComplianceRiskAssetLinkProjection link = mock(ComplianceRiskAssetLinkProjection.class);
        when(link.getAssetId()).thenReturn(assetId);
        when(link.getRiskKey()).thenReturn(riskKey);
        when(link.getRiskScore()).thenReturn(score);
        return link;
    }

    /**
     * Purpose:
     * Mocks one row of the control to asset join with a passing control.
     *
     * Bigger picture:
     * The service reads links as projections, so a mock stands in for the query row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param assetId ID of the asset the control protects
     * @param controlKey key of the control
     * @return the mocked link row
     */
    private static ComplianceControlLinkProjection controlLink(UUID assetId, String controlKey) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getOwnerId()).thenReturn(assetId);
        when(link.getControlKey()).thenReturn(controlKey);
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        return link;
    }

    /**
     * Purpose:
     * Pins that each listed asset carries only its own risks and controls, in the order the rows came, with the risk
     * level from the score and the criticality from the ratings.
     *
     * Bigger picture:
     * A link shown under the wrong asset would make a review treat the wrong system, so the grouping by asset ID must
     * be exact.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Pins that an empty list answers empty without reading any links.
     *
     * Bigger picture:
     * An IN query with no IDs is wasted work, and on some databases invalid SQL.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @SuppressWarnings("unchecked")
    @Test
    void listAssets_noAssets_readsNoLinks() {
        when(assetRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

        assertThat(service.listAssets(organizationId, new ComplianceAssetQueryRequest())).isEmpty();

        verify(riskRepository, never()).findAssetLinksByAssetIds(any(), anyCollection());
        verify(controlRepository, never()).findAssetLinksByAssetIds(any(), anyCollection());
    }

    /**
     * Purpose:
     * Pins that a single asset is built into its response with its ID, key and links.
     *
     * Bigger picture:
     * Create and update answer through this method, so the answer after a write matches the list entry.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toResponse_oneAsset_buildsItsResponse() {
        ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-03").build();

        ComplianceAssetResponse response = service.toResponse(organizationId, asset);

        assertThat(response.id()).isEqualTo(asset.getId());
        assertThat(response.key()).isEqualTo("AST-03");
        assertThat(response.risks()).isEmpty();
    }

    /**
     * Purpose:
     * Checks that a list of two assets saved by the same member loads that member once and names it on both rows.
     *
     * Bigger picture:
     * Assets keep their last editor as a plain user ID, so the editor names come from one user query per list,
     * never one per row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void listAssets_sameEditorOnTwoRows_loadsTheEditorOnce() {
        User editor = User.builder().id(UUID.randomUUID()).build();
        ComplianceAsset first = ComplianceAsset.builder().id(UUID.randomUUID()).updatedById(editor.getId()).build();
        ComplianceAsset second = ComplianceAsset.builder().id(UUID.randomUUID()).updatedById(editor.getId()).build();
        when(assetRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(first, second));
        when(userQueryService.getUserEntitiesByIds(List.of(editor.getId()))).thenReturn(List.of(editor));

        List<ComplianceAssetResponse> responses = service.listAssets(organizationId,
                new ComplianceAssetQueryRequest());

        assertThat(responses).extracting(ComplianceAssetResponse::updatedById)
                .containsExactly(editor.getId(), editor.getId());
        verify(userQueryService).getUserEntitiesByIds(List.of(editor.getId()));
    }
}
