package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.collector.ComplianceDiscoveryCollector;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceDiscoverySourceResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository;

/**
 * Purpose:
 * Pins the source list of discovery: only sources set up for the organization are listed, a source never synced
 * reads as idle with no missing finds, the missing count follows the last success, and a claim older than the stale
 * limit no longer counts as running.
 *
 * Bigger picture:
 * The Assets page shows this list as its last-sync line and the New badge, and decides from running whether "Sync
 * now" is offered, so a dead sync must not block it for good.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceDiscoveryQueryServiceImplUnitTest {

    // The fixed time of every test.
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    // The Azure collector, set up for the organization unless a test says otherwise.
    private final ComplianceDiscoveryCollector azure = mock(ComplianceDiscoveryCollector.class);

    // The GitHub collector, not set up for the organization unless a test says otherwise.
    private final ComplianceDiscoveryCollector github = mock(ComplianceDiscoveryCollector.class);

    // Answers the sync state rows of the organization.
    private final ComplianceDiscoverySourceRepository sourceRepository =
            mock(ComplianceDiscoverySourceRepository.class);

    // Answers the NEW and missing counts.
    private final ComplianceAssetRepository assetRepository = mock(ComplianceAssetRepository.class);

    // The service under test.
    private final ComplianceDiscoveryQueryServiceImpl service = new ComplianceDiscoveryQueryServiceImpl(
            List.of(azure, github), sourceRepository, assetRepository, Clock.fixed(NOW, ZoneOffset.UTC));

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(azure.source()).thenReturn(ComplianceAssetSource.AZURE);
        when(github.source()).thenReturn(ComplianceAssetSource.GITHUB);
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(github.isAvailable(organizationId)).thenReturn(false);
    }

    @Test
    void listSources_neverSynced_listsTheAvailableSourceIdleWithItsNewCount() {
        when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of());
        when(assetRepository.countByOrganizationIdAndSourceAndDiscoveryStatus(organizationId,
                ComplianceAssetSource.AZURE, ComplianceAssetDiscoveryStatus.NEW)).thenReturn(3L);

        List<ComplianceDiscoverySourceResponse> sources = service.listSources(organizationId);

        assertThat(sources).containsExactly(
                new ComplianceDiscoverySourceResponse(ComplianceAssetSource.AZURE, null, null, null, false, 3, 0));
        verify(assetRepository, never()).countByOrganizationIdAndSourceAndLastSeenAtBefore(any(), any(), any());
    }

    @Test
    void listSources_afterASuccess_countsTheFindsSeenBeforeIt() {
        Instant succeeded = NOW.minus(Duration.ofHours(5));
        ComplianceDiscoverySource state = ComplianceDiscoverySource.builder()
                .organizationId(organizationId)
                .source(ComplianceAssetSource.AZURE)
                .lastRunAt(succeeded)
                .lastSucceededAt(succeeded)
                .build();
        when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(state));
        when(assetRepository.countByOrganizationIdAndSourceAndDiscoveryStatus(organizationId,
                ComplianceAssetSource.AZURE, ComplianceAssetDiscoveryStatus.NEW)).thenReturn(1L);
        when(assetRepository.countByOrganizationIdAndSourceAndLastSeenAtBefore(organizationId,
                ComplianceAssetSource.AZURE, succeeded)).thenReturn(2L);

        List<ComplianceDiscoverySourceResponse> sources = service.listSources(organizationId);

        assertThat(sources).containsExactly(new ComplianceDiscoverySourceResponse(ComplianceAssetSource.AZURE,
                succeeded, succeeded, null, false, 1, 2));
    }

    @Test
    void listSources_failedOnly_keepsTheErrorAndCountsNoMissingFind() {
        ComplianceDiscoverySource state = ComplianceDiscoverySource.builder()
                .organizationId(organizationId)
                .source(ComplianceAssetSource.AZURE)
                .lastRunAt(NOW.minus(Duration.ofHours(1)))
                .lastError("AZR_UPS_006")
                .build();
        when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(state));

        ComplianceDiscoverySourceResponse source = service.listSources(organizationId).get(0);

        assertThat(source.lastError()).isEqualTo("AZR_UPS_006");
        assertThat(source.missingCount()).isZero();
        verify(assetRepository, never()).countByOrganizationIdAndSourceAndLastSeenAtBefore(any(), any(), any());
    }

    @Test
    void listSources_freshClaim_isRunning() {
        ComplianceDiscoverySource state = ComplianceDiscoverySource.builder()
                .organizationId(organizationId)
                .source(ComplianceAssetSource.AZURE)
                .runningSince(NOW.minus(Duration.ofMinutes(14)))
                .build();
        when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(state));

        assertThat(service.listSources(organizationId).get(0).running()).isTrue();
    }

    @Test
    void listSources_claimOlderThanTheStaleLimit_isNotRunning() {
        ComplianceDiscoverySource state = ComplianceDiscoverySource.builder()
                .organizationId(organizationId)
                .source(ComplianceAssetSource.AZURE)
                .runningSince(NOW.minus(Duration.ofMinutes(16)))
                .build();
        when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(state));

        assertThat(service.listSources(organizationId).get(0).running()).isFalse();
    }

    @Test
    void listSources_bothAvailable_listsAzureThenGithubWithTheirOwnState() {
        when(github.isAvailable(organizationId)).thenReturn(true);
        ComplianceDiscoverySource githubState = ComplianceDiscoverySource.builder()
                .organizationId(organizationId)
                .source(ComplianceAssetSource.GITHUB)
                .lastRunAt(NOW)
                .build();
        when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(githubState));
        when(assetRepository.countByOrganizationIdAndSourceAndDiscoveryStatus(eq(organizationId), any(),
                eq(ComplianceAssetDiscoveryStatus.NEW))).thenReturn(0L);

        List<ComplianceDiscoverySourceResponse> sources = service.listSources(organizationId);

        assertThat(sources).extracting(ComplianceDiscoverySourceResponse::source)
                .containsExactly(ComplianceAssetSource.AZURE, ComplianceAssetSource.GITHUB);
        assertThat(sources.get(0).lastRunAt()).isNull();
        assertThat(sources.get(1).lastRunAt()).isEqualTo(NOW);
    }
}
