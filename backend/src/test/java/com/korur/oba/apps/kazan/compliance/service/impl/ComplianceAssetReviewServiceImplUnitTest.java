package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.embedded.ComplianceAssetReviewEmbeddedUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapperImpl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetReviewValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins how a discovery review is applied: which rules run for each target, that keys are handed out only to IN_SCOPE
 * assets without one and before any other change, which fields each target sets or clears, and that a refused review
 * writes nothing, also when a selected find changed since the reviewer read it.
 *
 * Bigger picture:
 * The rules themselves live in the review validator, pinned by its own test; this test makes sure the service asks
 * them before its first write and answers through the asset query service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
class ComplianceAssetReviewServiceImplUnitTest {

    // The fixed time of every review.
    private static final Instant NOW = Instant.parse("2026-12-06T09:00:00Z");

    // Saves the reviewed assets.
    private final ComplianceAssetRepository assetRepository = mock(ComplianceAssetRepository.class);

    // Raises the asset key counter and reads the prefix.
    private final ComplianceSettingRepository settingRepository = mock(ComplianceSettingRepository.class);

    // The generated mapper, so the IN_SCOPE copy runs as in production.
    private final ComplianceAssetMapper assetMapper = new ComplianceAssetMapperImpl();

    // A real validator over mocked repositories, so the version check runs as in production.
    private final ComplianceAssetValidator assetValidator = new ComplianceAssetValidator(
            mock(ComplianceAssetRepository.class), mock(ComplianceRiskRepository.class), mock(LoggingService.class));

    // Builds the answer.
    private final ComplianceAssetQueryService assetQueryService = mock(ComplianceAssetQueryService.class);

    // The review rules, which pass unless a test says otherwise.
    private final ComplianceAssetReviewValidator reviewValidator = mock(ComplianceAssetReviewValidator.class);

    // The service under test.
    private final ComplianceAssetReviewServiceImpl service = new ComplianceAssetReviewServiceImpl(assetRepository,
            settingRepository, assetMapper, assetValidator, assetQueryService, reviewValidator,
            Clock.fixed(NOW, ZoneOffset.UTC),
            mock(LoggingService.class));

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The reviewing admin.
    private final User reviewer = User.builder().id(UUID.randomUUID()).build();

    /**
     * Purpose:
     * Builds a GitHub find with a random ID in the given review state, at version 2.
     *
     * Bigger picture:
     * Every review starts from finds of a sync, which carry a source, a resource type and a version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    private static ComplianceAsset find(ComplianceAssetDiscoveryStatus status) {
        return ComplianceAsset.builder()
                .id(UUID.randomUUID())
                .source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(status)
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .version(2)
                .build();
    }

    /**
     * Purpose:
     * Builds a review of the given finds, each with its current version, with one level for all three ratings.
     *
     * Bigger picture:
     * Tests vary only the target and the value its rule reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    private static ComplianceAssetReviewUpdateRequest request(List<ComplianceAsset> assets,
                                                        ComplianceAssetDiscoveryStatus target, String ownerRole,
                                                        ComplianceAssetLevel level, UUID parentId, String note) {
        List<ComplianceAssetReviewEmbeddedUpdateRequest> items = new ArrayList<>();
        // Each find is sent with the version it has, as an up-to-date review table would send it.
        for (ComplianceAsset asset : assets) {
            items.add(new ComplianceAssetReviewEmbeddedUpdateRequest(asset.getId(), asset.getVersion()));
        }
        return new ComplianceAssetReviewUpdateRequest(items, target, ownerRole, level, level, level, parentId, note);
    }

    /**
     * Purpose:
     * Collects the IDs of the finds in their order.
     *
     * Bigger picture:
     * The validator is stubbed with the ID set the service passes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    private static Set<UUID> idsOf(List<ComplianceAsset> assets) {
        Set<UUID> ids = new LinkedHashSet<>();
        // The service looks the finds up by their IDs in the order sent.
        for (ComplianceAsset asset : assets) {
            ids.add(asset.getId());
        }
        return ids;
    }

    /**
     * Purpose:
     * Checks that IN_SCOPE hands out a key only to a find without one, sets the stripped owner role and the ratings, and answers through the asset query service.
     *
     * Bigger picture:
     * A key once handed out is never changed, and the answer has the shape of a list row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Test
    void reviewAssets_inScope_issuesKeysOnlyToAssetsWithoutOneAndSetsTheRatings() {
        ComplianceAsset fresh = find(ComplianceAssetDiscoveryStatus.NEW);
        ComplianceAsset keyed = find(ComplianceAssetDiscoveryStatus.NEW);
        keyed.setNumber(3);
        keyed.setKey("KAST-03");
        List<ComplianceAsset> assets = List.of(fresh, keyed);
        ComplianceAssetReviewUpdateRequest request = request(assets, ComplianceAssetDiscoveryStatus.IN_SCOPE,
                " Platform Lead ", ComplianceAssetLevel.HIGH, null, null);
        when(reviewValidator.ensureAllDiscovered(organizationId, idsOf(assets))).thenReturn(assets);
        when(settingRepository.incrementAndGetAssetKeyCounter(organizationId)).thenReturn(7);
        when(settingRepository.findAssetKeyPrefixByOrganizationId(organizationId)).thenReturn(Optional.of("KAST"));
        when(assetRepository.saveAllAndFlush(assets)).thenReturn(assets);
        List<ComplianceAssetListResponse> answer = List.of();
        when(assetQueryService.toListResponses(organizationId, assets)).thenReturn(answer);

        List<ComplianceAssetListResponse> responses = service.reviewAssets(reviewer, organizationId, request);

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
            assertThat(asset.getReviewedById()).isEqualTo(reviewer.getId());
            assertThat(asset.getReviewedAt()).isEqualTo(NOW);
        }
    }

    /**
     * Purpose:
     * Checks that an incomplete IN_SCOPE review hands out no key and writes nothing.
     *
     * Bigger picture:
     * A refused review must not use up a number of the key counter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Test
    void reviewAssets_inScopeIncomplete_issuesNoKeyAndWritesNothing() {
        ComplianceAsset fresh = find(ComplianceAssetDiscoveryStatus.NEW);
        List<ComplianceAsset> assets = List.of(fresh);
        ComplianceAssetReviewUpdateRequest request = request(assets, ComplianceAssetDiscoveryStatus.IN_SCOPE, null, null,
                null, null);
        when(reviewValidator.ensureAllDiscovered(organizationId, idsOf(assets))).thenReturn(assets);
        doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_REVIEW_INCOMPLETE))
                .when(reviewValidator).validateInScopeComplete(organizationId, assets, request);

        assertThatThrownBy(() -> service.reviewAssets(reviewer, organizationId, request))
                .isInstanceOf(ValidationException.class);

        verify(settingRepository, never()).incrementAndGetAssetKeyCounter(any());
        verify(assetRepository, never()).saveAllAndFlush(anyList());
        assertThat(fresh.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
    }

    /**
     * Purpose:
     * Checks that LINKED checks the parent, then the risks, before it saves the part with its parent ID and reviewer.
     *
     * Bigger picture:
     * A part never points at a parent that cannot take parts, and a risk never loses its asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Test
    void reviewAssets_linked_checksTheParentThenTheRisksAndSetsThePart() {
        ComplianceAsset part = find(ComplianceAssetDiscoveryStatus.NEW);
        ComplianceAsset parent = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        List<ComplianceAsset> assets = List.of(part);
        Set<UUID> ids = idsOf(assets);
        ComplianceAssetReviewUpdateRequest request = request(assets, ComplianceAssetDiscoveryStatus.LINKED, null, null,
                parent.getId(), null);
        when(reviewValidator.ensureAllDiscovered(organizationId, ids)).thenReturn(assets);
        when(reviewValidator.ensureParent(organizationId, ids, parent.getId())).thenReturn(parent);
        when(assetRepository.saveAllAndFlush(assets)).thenReturn(assets);

        service.reviewAssets(reviewer, organizationId, request);

        InOrder order = inOrder(reviewValidator, assetRepository);
        order.verify(reviewValidator).ensureParent(organizationId, ids, parent.getId());
        order.verify(reviewValidator).ensureNoRisks(organizationId, ids, ComplianceAssetDiscoveryStatus.LINKED);
        order.verify(assetRepository).saveAllAndFlush(assets);
        assertThat(part.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.LINKED);
        assertThat(part.getPartOfId()).isEqualTo(parent.getId());
        assertThat(part.getReviewedById()).isEqualTo(reviewer.getId());
    }

    /**
     * Purpose:
     * Checks that IGNORED checks the stripped note and the risks and stores the note without a parent.
     *
     * Bigger picture:
     * An auditor reads why a find is outside the ISMS scope.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Test
    void reviewAssets_ignored_checksTheStrippedNoteAndTheRisksAndStoresTheNote() {
        ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.IN_SCOPE);
        List<ComplianceAsset> assets = List.of(asset);
        Set<UUID> ids = idsOf(assets);
        ComplianceAssetReviewUpdateRequest request = request(assets, ComplianceAssetDiscoveryStatus.IGNORED, null, null,
                null, "  dev sandbox ");
        when(reviewValidator.ensureAllDiscovered(organizationId, ids)).thenReturn(assets);
        when(assetRepository.saveAllAndFlush(assets)).thenReturn(assets);

        service.reviewAssets(reviewer, organizationId, request);

        verify(reviewValidator).validateReviewNote(organizationId, ids, "dev sandbox");
        verify(reviewValidator).ensureNoRisks(organizationId, ids, ComplianceAssetDiscoveryStatus.IGNORED);
        assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IGNORED);
        assertThat(asset.getReviewNote()).isEqualTo("dev sandbox");
        assertThat(asset.getPartOfId()).isNull();
    }

    /**
     * Purpose:
     * Checks that IGNORED with linked risks writes nothing.
     *
     * Bigger picture:
     * A risk scenario must keep its asset, so the user moves the risk first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Test
    void reviewAssets_ignoredWithRisks_writesNothing() {
        ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.IN_SCOPE);
        List<ComplianceAsset> assets = List.of(asset);
        Set<UUID> ids = idsOf(assets);
        ComplianceAssetReviewUpdateRequest request = request(assets, ComplianceAssetDiscoveryStatus.IGNORED, null, null,
                null, "dev sandbox");
        when(reviewValidator.ensureAllDiscovered(organizationId, ids)).thenReturn(assets);
        doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_REVIEW_HAS_RISKS))
                .when(reviewValidator).ensureNoRisks(organizationId, ids, ComplianceAssetDiscoveryStatus.IGNORED);

        assertThatThrownBy(() -> service.reviewAssets(reviewer, organizationId, request))
                .isInstanceOf(ConflictException.class);

        verify(assetRepository, never()).saveAllAndFlush(anyList());
        assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IN_SCOPE);
    }

    /**
     * Purpose:
     * Checks that NEW checks the risks, clears the review fields and keeps the key.
     *
     * Bigger picture:
     * A number is never reused, so a find that comes back in scope shows the same key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Test
    void reviewAssets_backToNew_checksTheRisksClearsTheReviewAndKeepsTheKey() {
        ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.IGNORED);
        asset.setNumber(4);
        asset.setKey("KAST-04");
        asset.setReviewNote("dev sandbox");
        asset.setReviewedById(reviewer.getId());
        asset.setReviewedAt(NOW.minusSeconds(60));
        List<ComplianceAsset> assets = List.of(asset);
        Set<UUID> ids = idsOf(assets);
        ComplianceAssetReviewUpdateRequest request = request(assets, ComplianceAssetDiscoveryStatus.NEW, null, null, null,
                null);
        when(reviewValidator.ensureAllDiscovered(organizationId, ids)).thenReturn(assets);
        when(assetRepository.saveAllAndFlush(assets)).thenReturn(assets);

        service.reviewAssets(reviewer, organizationId, request);

        verify(reviewValidator).ensureNoRisks(organizationId, ids, ComplianceAssetDiscoveryStatus.NEW);
        verify(reviewValidator, never()).validateReviewNote(any(), any(), any());
        verify(reviewValidator, never()).ensureParent(any(), any(), any());
        assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
        assertThat(asset.getReviewNote()).isNull();
        assertThat(asset.getReviewedById()).isNull();
        assertThat(asset.getReviewedAt()).isNull();
        assertThat(asset.getKey()).isEqualTo("KAST-04");
        verify(settingRepository, never()).incrementAndGetAssetKeyCounter(eq(organizationId));
    }

    /**
     * Purpose:
     * Checks that a review whose find changed since the reviewer read it is refused with the stored version and writes nothing.
     *
     * Bigger picture:
     * Two admins can review the same finds; the later review must not overwrite the earlier one unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Test
    void reviewAssets_staleVersion_refusesWithTheStoredVersionAndWritesNothing() {
        ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.NEW);
        List<ComplianceAsset> assets = List.of(asset);
        ComplianceAssetReviewUpdateRequest request = new ComplianceAssetReviewUpdateRequest(
                List.of(new ComplianceAssetReviewEmbeddedUpdateRequest(asset.getId(), 1)), ComplianceAssetDiscoveryStatus.IGNORED,
                null, null, null, null, null, "dev sandbox");
        when(reviewValidator.ensureAllDiscovered(organizationId, idsOf(assets))).thenReturn(assets);

        assertThatThrownBy(() -> service.reviewAssets(reviewer, organizationId, request))
                .isInstanceOfSatisfying(ConflictException.class, conflict -> {
                    assertThat(conflict.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_VERSION_OUTDATED.getCode());
                    assertThat(conflict.getErrorValues()).containsEntry("version", 2L);
                });

        verify(reviewValidator, never()).validateReviewNote(any(), any(), any());
        verify(assetRepository, never()).saveAllAndFlush(anyList());
        assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
    }

    /**
     * Purpose:
     * Checks that an IN_SCOPE review that leaves out the owner role and the ratings keeps the find's own.
     *
     * Bigger picture:
     * A find that was in scope before goes back in scope without retyping its ratings.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Test
    void reviewAssets_inScopeWithoutValues_keepsTheFindsOwnRatings() {
        ComplianceAsset asset = find(ComplianceAssetDiscoveryStatus.NEW);
        asset.setOwnerRole("CTO");
        asset.setConfidentiality(ComplianceAssetLevel.LOW);
        asset.setKey("KAST-02");
        List<ComplianceAsset> assets = List.of(asset);
        ComplianceAssetReviewUpdateRequest request = request(assets, ComplianceAssetDiscoveryStatus.IN_SCOPE, "   ", null,
                null, null);
        when(reviewValidator.ensureAllDiscovered(organizationId, idsOf(assets))).thenReturn(assets);
        when(assetRepository.saveAllAndFlush(assets)).thenReturn(assets);

        service.reviewAssets(reviewer, organizationId, request);

        assertThat(asset.getOwnerRole()).isEqualTo("CTO");
        assertThat(asset.getConfidentiality()).isEqualTo(ComplianceAssetLevel.LOW);
        assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IN_SCOPE);
    }
}
