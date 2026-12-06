package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.mockito.InOrder;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetReviewValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins how a discovery review is applied: which rules run for each target, that keys are handed out only to IN_SCOPE
 * assets without one and before any other change, which fields each target sets or clears, and that a refused review
 * writes nothing.
 *
 * Bigger picture:
 * The rules themselves live in the review validator, pinned by its own test; this test makes sure the service asks
 * them before its first write and answers through the asset query service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceAssetReviewServiceImplUnitTest {

    // The fixed time of every review.
    private static final Instant NOW = Instant.parse("2026-12-06T09:00:00Z");

    // Saves the reviewed assets.
    private final ComplianceAssetRepository assetRepository = mock(ComplianceAssetRepository.class);

    // Raises the asset key counter and reads the prefix.
    private final ComplianceSettingRepository settingRepository = mock(ComplianceSettingRepository.class);

    // Real default methods, so blank texts strip to null as in production.
    private final ComplianceAssetMapper assetMapper = mock(ComplianceAssetMapper.class, CALLS_REAL_METHODS);

    // Builds the answer.
    private final ComplianceAssetQueryService assetQueryService = mock(ComplianceAssetQueryService.class);

    // The review rules, which pass unless a test says otherwise.
    private final ComplianceAssetReviewValidator reviewValidator = mock(ComplianceAssetReviewValidator.class);

    // The service under test.
    private final ComplianceAssetReviewServiceImpl service = new ComplianceAssetReviewServiceImpl(assetRepository,
            settingRepository, assetMapper, assetQueryService, reviewValidator, Clock.fixed(NOW, ZoneOffset.UTC),
            mock(LoggingService.class));

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The reviewing admin.
    private final User reviewer = User.builder().id(UUID.randomUUID()).build();

    private static ComplianceAsset find(ComplianceAssetDiscoveryStatus status) {
        return ComplianceAsset.builder()
                .id(UUID.randomUUID())
                .source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(status)
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .build();
    }

    private static ComplianceAssetReviewRequest request(List<ComplianceAsset> assets,
                                                        ComplianceAssetDiscoveryStatus target, String ownerRole,
                                                        ComplianceAssetLevel level, UUID parentId, String note) {
        List<UUID> ids = new ArrayList<>();
        for (ComplianceAsset asset : assets) {
            ids.add(asset.getId());
        }
        return new ComplianceAssetReviewRequest(ids, target, ownerRole, level, level, level, parentId, note);
    }

    private static Set<UUID> idsOf(List<ComplianceAsset> assets) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (ComplianceAsset asset : assets) {
            ids.add(asset.getId());
        }
        return ids;
    }

    @Test
    void reviewAssets_inScope_issuesKeysOnlyToAssetsWithoutOneAndSetsTheRatings() {
        ComplianceAsset fresh = find(ComplianceAssetDiscoveryStatus.NEW);
        ComplianceAsset keyed = find(ComplianceAssetDiscoveryStatus.NEW);
        keyed.setNumber(3);
        keyed.setKey("KAST-03");
        List<ComplianceAsset> assets = List.of(fresh, keyed);
        ComplianceAssetReviewRequest request = request(assets, ComplianceAssetDiscoveryStatus.IN_SCOPE,
                " Platform Lead ", ComplianceAssetLevel.HIGH, null, null);
        when(reviewValidator.ensureAllDiscovered(organizationId, idsOf(assets))).thenReturn(assets);
        when(settingRepository.incrementAndGetAssetKeyCounter(organizationId)).thenReturn(7);
        when(settingRepository.findAssetKeyPrefixByOrganizationId(organizationId)).thenReturn(Optional.of("KAST"));
        when(assetRepository.saveAll(assets)).thenReturn(assets);
        List<ComplianceAssetResponse> answer = List.of();
        when(assetQueryService.toResponses(organizationId, assets)).thenReturn(answer);

        List<ComplianceAssetResponse> responses = service.reviewAssets(reviewer, organizationId, request);

        assertThat(responses).isSameAs(answer);
        verify(reviewValidator).validateInScopeComplete(organizationId, assets, request);
        verify(reviewValidator, never()).ensureNoRisks(any(), any(), any());
        assertThat(fresh.getKey()).isEqualTo("KAST-07");
        assertThat(fresh.getNumber()).isEqualTo(7);
        assertThat(keyed.getKey()).isEqualTo("KAST-03");
        for (ComplianceAsset asset : assets) {
            assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IN_SCOPE);
            assertThat(asset.getOwnerRole()).isEqualTo("Platform Lead");
            assertThat(asset.getConfidentiality()).isEqualTo(ComplianceAssetLevel.HIGH);
            assertThat(asset.getReviewedBy()).isSameAs(reviewer);
            assertThat(asset.getReviewedAt()).isEqualTo(NOW);
        }
    }

    @Test
    void reviewAssets_inScopeIncomplete_issuesNoKeyAndWritesNothing() {
        ComplianceAsset fresh = find(ComplianceAssetDiscoveryStatus.NEW);
        List<ComplianceAsset> assets = List.of(fresh);
        ComplianceAssetReviewRequest request = request(assets, ComplianceAssetDiscoveryStatus.IN_SCOPE, null, null,
                null, null);
        when(reviewValidator.ensureAllDiscovered(organizationId, idsOf(assets))).thenReturn(assets);
        doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE))
                .when(reviewValidator).validateInScopeComplete(organizationId, assets, request);

        assertThatThrownBy(() -> service.reviewAssets(reviewer, organizationId, request))
                .isInstanceOf(ValidationException.class);

        verify(settingRepository, never()).incrementAndGetAssetKeyCounter(any());
        verify(assetRepository, never()).saveAll(anyList());
        assertThat(fresh.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
    }

    @Test
    void reviewAssets_linked_checksTheParentThenTheRisksAndSetsThePart() {
        ComplianceAsset part = find(ComplianceAssetDiscoveryStatus.NEW);
        ComplianceAsset parent = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        List<ComplianceAsset> assets = List.of(part);
        Set<UUID> ids = idsOf(assets);
        ComplianceAssetReviewRequest request = request(assets, ComplianceAssetDiscoveryStatus.LINKED, null, null,
                parent.getId(), null);
        when(reviewValidator.ensureAllDiscovered(organizationId, ids)).thenReturn(assets);
        when(reviewValidator.ensureParent(organizationId, ids, parent.getId())).thenReturn(parent);
        when(assetRepository.saveAll(assets)).thenReturn(assets);

        service.reviewAssets(reviewer, organizationId, request);

        InOrder order = inOrder(reviewValidator, assetRepository);
        order.verify(reviewValidator).ensureParent(organizationId, ids, parent.getId());
        order.verify(reviewValidator).ensureNoRisks(organizationId, ids, ComplianceAssetDiscoveryStatus.LINKED);
        order.verify(assetRepository).saveAll(assets);
        assertThat(part.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.LINKED);
        assertThat(part.getPartOf()).isSameAs(parent);
        assertThat(part.getReviewedBy()).isSameAs(reviewer);
    }

    @Test
    void reviewAssets_ignored_checksTheStrippedNoteAndTheRisksAndStoresTheNote() {
        ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.IN_SCOPE);
        List<ComplianceAsset> assets = List.of(asset);
        Set<UUID> ids = idsOf(assets);
        ComplianceAssetReviewRequest request = request(assets, ComplianceAssetDiscoveryStatus.IGNORED, null, null,
                null, "  dev sandbox ");
        when(reviewValidator.ensureAllDiscovered(organizationId, ids)).thenReturn(assets);
        when(assetRepository.saveAll(assets)).thenReturn(assets);

        service.reviewAssets(reviewer, organizationId, request);

        verify(reviewValidator).validateReviewNote(organizationId, ids, "dev sandbox");
        verify(reviewValidator).ensureNoRisks(organizationId, ids, ComplianceAssetDiscoveryStatus.IGNORED);
        assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IGNORED);
        assertThat(asset.getReviewNote()).isEqualTo("dev sandbox");
        assertThat(asset.getPartOf()).isNull();
    }

    @Test
    void reviewAssets_ignoredWithRisks_writesNothing() {
        ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.IN_SCOPE);
        List<ComplianceAsset> assets = List.of(asset);
        Set<UUID> ids = idsOf(assets);
        ComplianceAssetReviewRequest request = request(assets, ComplianceAssetDiscoveryStatus.IGNORED, null, null,
                null, "dev sandbox");
        when(reviewValidator.ensureAllDiscovered(organizationId, ids)).thenReturn(assets);
        doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_REVIEW_HAS_RISKS))
                .when(reviewValidator).ensureNoRisks(organizationId, ids, ComplianceAssetDiscoveryStatus.IGNORED);

        assertThatThrownBy(() -> service.reviewAssets(reviewer, organizationId, request))
                .isInstanceOf(ConflictException.class);

        verify(assetRepository, never()).saveAll(anyList());
        assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IN_SCOPE);
    }

    @Test
    void reviewAssets_backToNew_checksTheRisksClearsTheReviewAndKeepsTheKey() {
        ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.IGNORED);
        asset.setNumber(4);
        asset.setKey("KAST-04");
        asset.setReviewNote("dev sandbox");
        asset.setReviewedBy(reviewer);
        asset.setReviewedAt(NOW.minusSeconds(60));
        List<ComplianceAsset> assets = List.of(asset);
        Set<UUID> ids = idsOf(assets);
        ComplianceAssetReviewRequest request = request(assets, ComplianceAssetDiscoveryStatus.NEW, null, null, null,
                null);
        when(reviewValidator.ensureAllDiscovered(organizationId, ids)).thenReturn(assets);
        when(assetRepository.saveAll(assets)).thenReturn(assets);

        service.reviewAssets(reviewer, organizationId, request);

        verify(reviewValidator).ensureNoRisks(organizationId, ids, ComplianceAssetDiscoveryStatus.NEW);
        verify(reviewValidator, never()).validateReviewNote(any(), any(), any());
        verify(reviewValidator, never()).ensureParent(any(), any(), any());
        assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
        assertThat(asset.getReviewNote()).isNull();
        assertThat(asset.getReviewedBy()).isNull();
        assertThat(asset.getReviewedAt()).isNull();
        assertThat(asset.getKey()).isEqualTo("KAST-04");
        verify(settingRepository, never()).incrementAndGetAssetKeyCounter(eq(organizationId));
    }
}
