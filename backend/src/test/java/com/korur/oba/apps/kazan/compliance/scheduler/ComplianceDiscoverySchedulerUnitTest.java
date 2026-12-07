package com.korur.oba.apps.kazan.compliance.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.collector.ComplianceDiscoveryCollector;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoverySyncService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the daily discovery run: every organization each provider can read is synced, one failing organization does
 * not stop the others, and without an organization nothing is synced.
 *
 * Bigger picture:
 * The run has no caller to report to, so a failure of one organization must stay with that organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@DisplayName("Daily discovery run")
class ComplianceDiscoverySchedulerUnitTest {

    // The Azure collector.
    private final ComplianceDiscoveryCollector azure = mock(ComplianceDiscoveryCollector.class);

    // The GitHub collector.
    private final ComplianceDiscoveryCollector github = mock(ComplianceDiscoveryCollector.class);

    // Runs one sync of one source for one organization.
    private final ComplianceDiscoverySyncService syncService = mock(ComplianceDiscoverySyncService.class);

    // The scheduler under test, with both collectors.
    private final ComplianceDiscoveryScheduler scheduler =
            new ComplianceDiscoveryScheduler(List.of(azure, github), syncService, mock(LoggingService.class));

    /**
     * Purpose:
     * Makes the Azure collector answer AZURE and the GitHub collector GITHUB.
     *
     * Bigger picture:
     * The run syncs each organization under the source of the collector that listed it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    private void bothCollectorsNameTheirSource() {
        when(azure.source()).thenReturn(ComplianceAssetSource.AZURE);
        when(github.source()).thenReturn(ComplianceAssetSource.GITHUB);
    }

    @Nested
    @DisplayName("Syncing every organization of every provider")
    class SyncAll {

        @Test
        @DisplayName("Each organization a provider can read is synced for that provider, and only for it")
        void organizationsOfEachProvider_areSyncedForThatProvider() {
            // Arrange: Azure can read two organizations, GitHub only the first.
            UUID firstOrganization = UUID.randomUUID();
            UUID secondOrganization = UUID.randomUUID();
            bothCollectorsNameTheirSource();
            when(azure.listAvailableOrganizationIds()).thenReturn(List.of(firstOrganization, secondOrganization));
            when(github.listAvailableOrganizationIds()).thenReturn(List.of(firstOrganization));

            // Act: the daily run starts.
            scheduler.syncAll();

            // Assert: three syncs, and the second organization is not synced from GitHub.
            verify(syncService).sync(firstOrganization, ComplianceAssetSource.AZURE);
            verify(syncService).sync(secondOrganization, ComplianceAssetSource.AZURE);
            verify(syncService).sync(firstOrganization, ComplianceAssetSource.GITHUB);
            verify(syncService, never()).sync(secondOrganization, ComplianceAssetSource.GITHUB);
        }

        @Test
        @DisplayName("A failing organization does not stop the run for the next organization or provider")
        void oneOrganizationFails_runGoesOn() {
            // Arrange: the Azure sync of the first organization fails.
            UUID failingOrganization = UUID.randomUUID();
            UUID nextOrganization = UUID.randomUUID();
            bothCollectorsNameTheirSource();
            when(azure.listAvailableOrganizationIds()).thenReturn(List.of(failingOrganization, nextOrganization));
            when(github.listAvailableOrganizationIds()).thenReturn(List.of(failingOrganization));
            when(syncService.sync(failingOrganization, ComplianceAssetSource.AZURE))
                    .thenThrow(new IllegalStateException("boom"));

            // Act: the daily run starts.
            scheduler.syncAll();

            // Assert: the next Azure organization and the GitHub sync still run.
            verify(syncService).sync(nextOrganization, ComplianceAssetSource.AZURE);
            verify(syncService).sync(failingOrganization, ComplianceAssetSource.GITHUB);
        }

        @Test
        @DisplayName("Without an organization to read, nothing is synced")
        void noOrganization_syncsNothing() {
            // Arrange: no provider can read any organization.
            when(azure.listAvailableOrganizationIds()).thenReturn(List.of());
            when(github.listAvailableOrganizationIds()).thenReturn(List.of());

            // Act: the daily run starts.
            scheduler.syncAll();

            // Assert: no sync was started.
            verifyNoInteractions(syncService);
        }
    }
}
