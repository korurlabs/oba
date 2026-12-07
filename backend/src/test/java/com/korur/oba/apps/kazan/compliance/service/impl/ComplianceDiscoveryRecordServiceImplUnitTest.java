package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveredResource;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the writes of a discovery sync: the claim takes over a claim older than 15 minutes, a new find is inserted as
 * NEW with its default category, location and equal first and last seen, a known find gets only its provider columns
 * refreshed, and the run's end is stored on success and on failure.
 *
 * Bigger picture:
 * A sync must never overwrite what a reviewer decided, and a dead sync must not block the next one for good. The
 * stored last success decides which finds look missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceDiscoveryRecordServiceImplUnitTest {

    // The start of the run in every test.
    private static final Instant RUN_START = Instant.parse("2026-12-06T05:00:00Z");

    // The clock's time, after the run started.
    private static final Instant NOW = Instant.parse("2026-12-06T05:02:00Z");

    // Takes the claim and the end of the run.
    private final ComplianceDiscoverySourceRepository sourceRepository =
            mock(ComplianceDiscoverySourceRepository.class);

    // Answers the known finds and saves the upserted ones.
    private final ComplianceAssetRepository assetRepository = mock(ComplianceAssetRepository.class);

    // The service under test.
    private final ComplianceDiscoveryRecordServiceImpl service = new ComplianceDiscoveryRecordServiceImpl(
            sourceRepository, assetRepository, Clock.fixed(NOW, ZoneOffset.UTC), mock(LoggingService.class));

    // The organization the sync runs for.
    private final UUID organizationId = UUID.randomUUID();

    @Test
    void claim_rowClaimed_isTrueAndTakesOverClaimsOlderThanFifteenMinutes() {
        Instant staleBefore = RUN_START.minus(Duration.ofMinutes(15));
        when(sourceRepository.claim(organizationId, "AZURE", RUN_START, staleBefore))
                .thenReturn(List.of(organizationId));

        assertThat(service.claim(organizationId, ComplianceAssetSource.AZURE, RUN_START)).isTrue();
    }

    @Test
    void claim_heldByAnotherSync_isFalse() {
        when(sourceRepository.claim(organizationId, "GITHUB", RUN_START, RUN_START.minus(Duration.ofMinutes(15))))
                .thenReturn(List.of());

        assertThat(service.claim(organizationId, ComplianceAssetSource.GITHUB, RUN_START)).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void recordSucceeded_newFind_insertsItAsNewWithItsDefaultsThenEndsTheRun() {
        UUID subscriptionId = UUID.randomUUID();
        ComplianceDiscoveredResource resource = new ComplianceDiscoveredResource(
                ComplianceAssetResourceType.AZURE_KEY_VAULT, "/subscriptions/x/vaults/kv", "kv-prod", subscriptionId,
                "rg-prod", "westeurope", Map.of("env", "prod"), null);
        when(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.AZURE))
                .thenReturn(List.of());

        service.recordSucceeded(organizationId,
                new ComplianceDiscoveryResult(ComplianceAssetSource.AZURE, List.of(resource)), RUN_START);

        ArgumentCaptor<List<ComplianceAsset>> saved = ArgumentCaptor.forClass(List.class);
        verify(assetRepository, times(2)).saveAll(saved.capture());
        ComplianceAsset asset = saved.getAllValues().get(0).get(0);
        assertThat(asset.getOrganizationId()).isEqualTo(organizationId);
        assertThat(asset.getSource()).isEqualTo(ComplianceAssetSource.AZURE);
        assertThat(asset.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
        assertThat(asset.getName()).isEqualTo("kv-prod");
        assertThat(asset.getCategory()).isEqualTo(ComplianceAssetCategory.INFRASTRUCTURE);
        assertThat(asset.getLocation()).isEqualTo("Azure westeurope");
        assertThat(asset.getFirstSeenAt()).isEqualTo(RUN_START);
        assertThat(asset.getLastSeenAt()).isEqualTo(RUN_START);
        assertThat(asset.getSubscriptionId()).isEqualTo(subscriptionId);
        assertThat(asset.getTags()).isEqualTo(Map.of("env", "prod"));
        assertThat(asset.getKey()).isNull();
        assertThat(asset.getOwnerRole()).isNull();
        assertThat(asset.getConfidentiality()).isNull();
        verify(sourceRepository).recordSucceeded(organizationId, "AZURE", RUN_START);
    }

    @Test
    @SuppressWarnings("unchecked")
    void recordSucceeded_knownFind_refreshesProviderColumnsOnlyAndKeepsTheReview() {
        Instant firstSeen = RUN_START.minus(Duration.ofDays(3));
        ComplianceAsset known = ComplianceAsset.builder()
                .organizationId(organizationId)
                .name("Oba source code")
                .location("GitHub")
                .category(ComplianceAssetCategory.SOFTWARE)
                .source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(ComplianceAssetDiscoveryStatus.IGNORED)
                .reviewNote("archived fork")
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .externalId("42")
                .resourceName("example-org/old")
                .firstSeenAt(firstSeen)
                .lastSeenAt(firstSeen)
                .build();
        ComplianceDiscoveredResource resource = new ComplianceDiscoveredResource(
                ComplianceAssetResourceType.GITHUB_REPOSITORY, "42", "example-org/oba", null, null, null,
                Map.of("compliance", ""), "private");
        when(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.GITHUB))
                .thenReturn(List.of(known));

        service.recordSucceeded(organizationId,
                new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, List.of(resource)), RUN_START);

        ArgumentCaptor<List<ComplianceAsset>> saved = ArgumentCaptor.forClass(List.class);
        verify(assetRepository, times(2)).saveAll(saved.capture());
        assertThat(saved.getAllValues().get(0)).isEmpty();
        assertThat(saved.getAllValues().get(1)).containsExactly(known);
        assertThat(known.getResourceName()).isEqualTo("example-org/oba");
        assertThat(known.getDetail()).isEqualTo("private");
        assertThat(known.getTags()).isEqualTo(Map.of("compliance", ""));
        assertThat(known.getLastSeenAt()).isEqualTo(RUN_START);
        assertThat(known.getFirstSeenAt()).isEqualTo(firstSeen);
        assertThat(known.getName()).isEqualTo("Oba source code");
        assertThat(known.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.IGNORED);
        assertThat(known.getReviewNote()).isEqualTo("archived fork");
    }

    @Test
    @SuppressWarnings("unchecked")
    void recordSucceeded_sameExternalIdOfAnotherType_isANewFind() {
        ComplianceAsset organization = ComplianceAsset.builder()
                .organizationId(organizationId)
                .source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW)
                .resourceType(ComplianceAssetResourceType.GITHUB_ORGANIZATION)
                .externalId("7")
                .build();
        ComplianceDiscoveredResource repository = new ComplianceDiscoveredResource(
                ComplianceAssetResourceType.GITHUB_REPOSITORY, "7", "example-org/seven", null, null, null, Map.of(),
                "public");
        when(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.GITHUB))
                .thenReturn(List.of(organization));

        service.recordSucceeded(organizationId,
                new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, List.of(repository)), RUN_START);

        ArgumentCaptor<List<ComplianceAsset>> saved = ArgumentCaptor.forClass(List.class);
        verify(assetRepository, times(2)).saveAll(saved.capture());
        ComplianceAsset inserted = saved.getAllValues().get(0).get(0);
        assertThat(inserted).isNotSameAs(organization);
        assertThat(inserted.getResourceType()).isEqualTo(ComplianceAssetResourceType.GITHUB_REPOSITORY);
        assertThat(inserted.getLocation()).isEqualTo("GitHub");
    }

    @Test
    void recordSucceeded_noResources_stillEndsTheRunAsASuccess() {
        when(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.AZURE))
                .thenReturn(List.of());

        service.recordSucceeded(organizationId, new ComplianceDiscoveryResult(ComplianceAssetSource.AZURE, List.of()),
                RUN_START);

        verify(assetRepository, times(2)).saveAll(anyList());
        verify(assetRepository, never()).markSeen(any(), anyList(), any());
        verify(sourceRepository).recordSucceeded(organizationId, "AZURE", RUN_START);
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("A find the provider lists with the same data is only marked as seen, so its version stays")
    void recordSucceeded_unchangedFind_isMarkedSeenWithoutBeingSaved() {
        // Arrange: a stored repository whose provider data matches what GitHub lists now.
        Instant firstSeen = RUN_START.minus(Duration.ofDays(3));
        ComplianceAsset unchanged = aStoredRepository("42", "example-org/oba", Map.of("compliance", ""), "private",
                firstSeen);
        ComplianceDiscoveredResource sameRepository = new ComplianceDiscoveredResource(
                ComplianceAssetResourceType.GITHUB_REPOSITORY, "42", "example-org/oba", null, null, null,
                Map.of("compliance", ""), "private");
        when(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.GITHUB))
                .thenReturn(List.of(unchanged));

        // Act: the sync stores what GitHub lists.
        service.recordSucceeded(organizationId,
                new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, List.of(sameRepository)), RUN_START);

        // Assert: nothing is saved, the find is marked as seen in one statement, and the run ends as a success.
        ArgumentCaptor<List<ComplianceAsset>> saved = ArgumentCaptor.forClass(List.class);
        verify(assetRepository, times(2)).saveAll(saved.capture());
        assertThat(saved.getAllValues().get(0)).isEmpty();
        assertThat(saved.getAllValues().get(1)).isEmpty();
        verify(assetRepository).markSeen(organizationId, List.of(unchanged.getId()), RUN_START);
        assertThat(unchanged.getLastSeenAt()).isEqualTo(firstSeen);
        verify(sourceRepository).recordSucceeded(organizationId, "GITHUB", RUN_START);
    }

    @Test
    @DisplayName("A change in any provider column saves the find, and only that find")
    void recordSucceeded_oneFindChanged_savesOnlyThatFindAndMarksTheOtherSeen() {
        // Arrange: two stored repositories; GitHub now lists one of them with a new topic.
        Instant firstSeen = RUN_START.minus(Duration.ofDays(3));
        ComplianceAsset retagged = aStoredRepository("42", "example-org/oba", Map.of(), "private", firstSeen);
        ComplianceAsset unchanged = aStoredRepository("43", "example-org/docs", Map.of(), "public", firstSeen);
        ComplianceDiscoveredResource retaggedRepository = new ComplianceDiscoveredResource(
                ComplianceAssetResourceType.GITHUB_REPOSITORY, "42", "example-org/oba", null, null, null,
                Map.of("compliance", ""), "private");
        ComplianceDiscoveredResource sameRepository = new ComplianceDiscoveredResource(
                ComplianceAssetResourceType.GITHUB_REPOSITORY, "43", "example-org/docs", null, null, null,
                Map.of(), "public");
        when(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.GITHUB))
                .thenReturn(List.of(retagged, unchanged));

        // Act: the sync stores what GitHub lists.
        service.recordSucceeded(organizationId, new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB,
                List.of(retaggedRepository, sameRepository)), RUN_START);

        // Assert: the retagged find takes the new tags and is saved; the other one is only marked as seen.
        verify(assetRepository).saveAll(List.of(retagged));
        assertThat(retagged.getTags()).isEqualTo(Map.of("compliance", ""));
        assertThat(retagged.getLastSeenAt()).isEqualTo(RUN_START);
        verify(assetRepository).markSeen(organizationId, List.of(unchanged.getId()), RUN_START);
    }

    @Test
    @DisplayName("Unchanged finds are marked as seen in batches of 1000, below the database's parameter limit")
    void recordSucceeded_moreUnchangedFindsThanOneBatch_marksThemInBatches() {
        // Arrange: 1001 stored repositories that GitHub lists again with the same data.
        List<ComplianceAsset> storedFinds = new ArrayList<>();
        List<ComplianceDiscoveredResource> listedRepositories = new ArrayList<>();
        // Each stored repository is listed again by GitHub with the same name, topics and visibility.
        for (int index = 0; index < 1001; index++) {
            String externalId = String.valueOf(index);
            storedFinds.add(aStoredRepository(externalId, "example-org/r" + index, Map.of(), "private", RUN_START));
            listedRepositories.add(new ComplianceDiscoveredResource(ComplianceAssetResourceType.GITHUB_REPOSITORY,
                    externalId, "example-org/r" + index, null, null, null, Map.of(), "private"));
        }
        when(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.GITHUB))
                .thenReturn(storedFinds);

        // Act: the sync stores what GitHub lists.
        service.recordSucceeded(organizationId,
                new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, listedRepositories), RUN_START);

        // Assert: one statement for the first 1000 finds and one for the last.
        verify(assetRepository).markSeen(organizationId, identify(storedFinds.subList(0, 1000)), RUN_START);
        verify(assetRepository).markSeen(organizationId, identify(storedFinds.subList(1000, 1001)), RUN_START);
    }

    /** A stored, reviewed GitHub repository with an id, as the sync reads it from the database. */
    private ComplianceAsset aStoredRepository(String externalId, String resourceName, Map<String, String> tags,
                                              String detail, Instant seenAt) {
        ComplianceAsset asset = ComplianceAsset.builder()
                .organizationId(organizationId)
                .name(resourceName)
                .location("GitHub")
                .category(ComplianceAssetCategory.SOFTWARE)
                .source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW)
                .resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .externalId(externalId)
                .resourceName(resourceName)
                .tags(new LinkedHashMap<>(tags))
                .detail(detail)
                .firstSeenAt(seenAt)
                .lastSeenAt(seenAt)
                .build();
        asset.setId(UUID.randomUUID());
        return asset;
    }

    /** The ids of the finds, in order. */
    private static List<UUID> identify(List<ComplianceAsset> finds) {
        List<UUID> identities = new ArrayList<>();
        // Take the id of every find, keeping their order.
        for (ComplianceAsset find : finds) {
            identities.add(find.getId());
        }
        return identities;
    }

    @Test
    void recordFailed_storesTheErrorWithTheClockTime() {
        service.recordFailed(organizationId, ComplianceAssetSource.AZURE, "AZR_UPS_006");

        verify(sourceRepository).recordFailed(organizationId, "AZURE", NOW, "AZR_UPS_006");
    }
}
