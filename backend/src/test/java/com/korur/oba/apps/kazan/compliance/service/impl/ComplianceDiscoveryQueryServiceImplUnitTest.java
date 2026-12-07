package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
import com.korur.oba.dojo.logging.service.LoggingService;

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
 * @updated 2026-12-07
 */
@DisplayName("Discovery source list")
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
            List.of(azure, github), sourceRepository, assetRepository, Clock.fixed(NOW, ZoneOffset.UTC),
            mock(LoggingService.class));

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    /**
     * Purpose:
     * Names each collector's source and sets up Azure, but not GitHub, for the organization.
     *
     * Bigger picture:
     * Most rules hold for one listed source, so Azure alone is the default situation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @BeforeEach
    void setUp() {
        when(azure.source()).thenReturn(ComplianceAssetSource.AZURE);
        when(github.source()).thenReturn(ComplianceAssetSource.GITHUB);
        when(azure.isAvailable(organizationId)).thenReturn(true);
        when(github.isAvailable(organizationId)).thenReturn(false);
    }

    @Nested
    @DisplayName("Listing the discovery sources of an organization")
    class ListSources {

        @Test
        @DisplayName("A source set up but never synced is listed idle, with its new finds and no missing ones")
        void neverSynced_isListedIdleWithItsNewCount() {
            // Arrange: no sync state yet, and three new Azure finds.
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of());
            when(assetRepository.countByOrganizationIdAndSourceAndDiscoveryStatus(organizationId,
                    ComplianceAssetSource.AZURE, ComplianceAssetDiscoveryStatus.NEW)).thenReturn(3L);

            // Act: the Assets page asks for the source list.
            List<ComplianceDiscoverySourceResponse> sources = service.listSources(organizationId);

            // Assert: Azure alone, idle, three new and no missing, and the missing count is not even asked.
            assertThat(sources).containsExactly(
                    new ComplianceDiscoverySourceResponse(ComplianceAssetSource.AZURE, null, null, null, false, 3, 0));
            verify(assetRepository, never()).countByOrganizationIdAndSourceAndLastSeenAtBefore(any(), any(), any());
        }

        @Test
        @DisplayName("After a successful sync, a find last seen before that sync counts as missing")
        void afterASuccess_countsFindsSeenBeforeItAsMissing() {
            // Arrange: Azure succeeded five hours ago, with one new find and two finds not seen since.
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

            // Act: the Assets page asks for the source list.
            List<ComplianceDiscoverySourceResponse> sources = service.listSources(organizationId);

            // Assert: the last run and success, one new and two missing.
            assertThat(sources).containsExactly(new ComplianceDiscoverySourceResponse(ComplianceAssetSource.AZURE,
                    succeeded, succeeded, null, false, 1, 2));
        }

        @Test
        @DisplayName("A source that only ever failed shows its error and counts no missing find")
        void onlyFailed_showsTheErrorAndNoMissingFind() {
            // Arrange: Azure ran an hour ago and failed, and never succeeded.
            ComplianceDiscoverySource state = ComplianceDiscoverySource.builder()
                    .organizationId(organizationId)
                    .source(ComplianceAssetSource.AZURE)
                    .lastRunAt(NOW.minus(Duration.ofHours(1)))
                    .lastError("AZR_UPS_006")
                    .build();
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(state));

            // Act: the Assets page asks for the source list.
            ComplianceDiscoverySourceResponse source = service.listSources(organizationId).get(0);

            // Assert: the error is shown, nothing is missing, and the missing count is not even asked.
            assertThat(source.lastError()).isEqualTo("AZR_UPS_006");
            assertThat(source.missingCount()).isZero();
            verify(assetRepository, never()).countByOrganizationIdAndSourceAndLastSeenAtBefore(any(), any(), any());
        }

        @Test
        @DisplayName("A sync claimed within the stale limit is shown as running")
        void claimWithinTheStaleLimit_isRunning() {
            // Arrange: Azure was claimed fourteen minutes ago.
            ComplianceDiscoverySource state = ComplianceDiscoverySource.builder()
                    .organizationId(organizationId)
                    .source(ComplianceAssetSource.AZURE)
                    .runningSince(NOW.minus(Duration.ofMinutes(14)))
                    .build();
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(state));

            // Act and Assert: the source is running.
            assertThat(service.listSources(organizationId).get(0).running()).isTrue();
        }

        @Test
        @DisplayName("A claim older than the stale limit no longer counts as running, so a dead sync never blocks Sync now")
        void claimOlderThanTheStaleLimit_isNotRunning() {
            // Arrange: Azure was claimed sixteen minutes ago and never released.
            ComplianceDiscoverySource state = ComplianceDiscoverySource.builder()
                    .organizationId(organizationId)
                    .source(ComplianceAssetSource.AZURE)
                    .runningSince(NOW.minus(Duration.ofMinutes(16)))
                    .build();
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(state));

            // Act and Assert: the source is not running.
            assertThat(service.listSources(organizationId).get(0).running()).isFalse();
        }

        @Test
        @DisplayName("Both sources are listed, Azure first, each with its own sync state")
        void bothSetUp_listsAzureThenGithubWithTheirOwnState() {
            // Arrange: GitHub is set up too and has run now; Azure has no state.
            when(github.isAvailable(organizationId)).thenReturn(true);
            ComplianceDiscoverySource githubState = ComplianceDiscoverySource.builder()
                    .organizationId(organizationId)
                    .source(ComplianceAssetSource.GITHUB)
                    .lastRunAt(NOW)
                    .build();
            when(sourceRepository.findByOrganizationId(organizationId)).thenReturn(List.of(githubState));
            when(assetRepository.countByOrganizationIdAndSourceAndDiscoveryStatus(eq(organizationId), any(),
                    eq(ComplianceAssetDiscoveryStatus.NEW))).thenReturn(0L);

            // Act: the Assets page asks for the source list.
            List<ComplianceDiscoverySourceResponse> sources = service.listSources(organizationId);

            // Assert: Azure then GitHub, and only GitHub has a last run.
            assertThat(sources).extracting(ComplianceDiscoverySourceResponse::source)
                    .containsExactly(ComplianceAssetSource.AZURE, ComplianceAssetSource.GITHUB);
            assertThat(sources.get(0).lastRunAt()).isNull();
            assertThat(sources.get(1).lastRunAt()).isEqualTo(NOW);
        }
    }
}
