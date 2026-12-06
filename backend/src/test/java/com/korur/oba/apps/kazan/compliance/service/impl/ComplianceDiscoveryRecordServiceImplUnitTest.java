package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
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
        verify(assetRepository).saveAll(saved.capture());
        ComplianceAsset asset = saved.getValue().get(0);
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
                .resourceName("korurlabs/old")
                .firstSeenAt(firstSeen)
                .lastSeenAt(firstSeen)
                .build();
        ComplianceDiscoveredResource resource = new ComplianceDiscoveredResource(
                ComplianceAssetResourceType.GITHUB_REPOSITORY, "42", "korurlabs/oba", null, null, null,
                Map.of("compliance", ""), "private");
        when(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.GITHUB))
                .thenReturn(List.of(known));

        service.recordSucceeded(organizationId,
                new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, List.of(resource)), RUN_START);

        ArgumentCaptor<List<ComplianceAsset>> saved = ArgumentCaptor.forClass(List.class);
        verify(assetRepository).saveAll(saved.capture());
        assertThat(saved.getValue()).containsExactly(known);
        assertThat(known.getResourceName()).isEqualTo("korurlabs/oba");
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
                ComplianceAssetResourceType.GITHUB_REPOSITORY, "7", "korurlabs/seven", null, null, null, Map.of(),
                "public");
        when(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.GITHUB))
                .thenReturn(List.of(organization));

        service.recordSucceeded(organizationId,
                new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, List.of(repository)), RUN_START);

        ArgumentCaptor<List<ComplianceAsset>> saved = ArgumentCaptor.forClass(List.class);
        verify(assetRepository).saveAll(saved.capture());
        ComplianceAsset inserted = saved.getValue().get(0);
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

        verify(assetRepository).saveAll(anyList());
        verify(sourceRepository).recordSucceeded(organizationId, "AZURE", RUN_START);
    }

    @Test
    void recordFailed_storesTheErrorWithTheClockTime() {
        service.recordFailed(organizationId, ComplianceAssetSource.AZURE, "AZR_UPS_006");

        verify(sourceRepository).recordFailed(organizationId, "AZURE", NOW, "AZR_UPS_006");
    }
}
