package com.korur.oba.apps.kazan.backup.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceSyncService;
import com.korur.oba.apps.kazan.backup.service.BackupVaultDiscoveryService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the hourly run: vaults are discovered first, then every source is checked, and one failure never stops the rest.
 *
 * Bigger picture:
 * A storage account a vault started backing up is added by the discovery, so it must be added before the source checks
 * for the new source to be checked in the same run. A broken vault or source must not stop every other organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Hourly backup check")
class BackupSourceSyncSchedulerUnitTest {

    @Mock
    private BackupSourceQueryService sourceQueryService;

    @Mock
    private BackupVaultDiscoveryService vaultDiscoveryService;

    @Mock
    private BackupSourceSyncService sourceSyncService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private BackupSourceSyncScheduler scheduler;

    @Nested
    @DisplayName("Checking every vault and source")
    class SyncSources {

        @Test
        @DisplayName("One source that fails does not stop the others from being checked")
        void oneSourceFails_theOthersAreStillSynced() {
            // Arrange
            UUID first = UUID.randomUUID();
            UUID broken = UUID.randomUUID();
            UUID last = UUID.randomUUID();
            when(sourceQueryService.listSourceIds()).thenReturn(List.of(first, broken, last));
            doThrow(new IllegalStateException("broken row")).when(sourceSyncService).syncSource(broken);

            // Act
            scheduler.syncSources();

            // Assert
            verify(sourceSyncService).syncSource(first);
            verify(sourceSyncService).syncSource(broken);
            verify(sourceSyncService).syncSource(last);
        }

        @Test
        @DisplayName("One vault that fails does not stop the other vaults or the source checks")
        void oneVaultFails_theOthersAreStillDiscovered() {
            // Arrange
            UUID first = UUID.randomUUID();
            UUID broken = UUID.randomUUID();
            UUID last = UUID.randomUUID();
            UUID source = UUID.randomUUID();
            when(sourceQueryService.listVaultIds()).thenReturn(List.of(first, broken, last));
            when(sourceQueryService.listSourceIds()).thenReturn(List.of(source));
            doThrow(new IllegalStateException("broken row")).when(vaultDiscoveryService).discoverVault(broken);

            // Act
            scheduler.syncSources();

            // Assert
            verify(vaultDiscoveryService).discoverVault(first);
            verify(vaultDiscoveryService).discoverVault(broken);
            verify(vaultDiscoveryService).discoverVault(last);
            verify(sourceSyncService).syncSource(source);
        }

        @Test
        @DisplayName("Every vault is discovered before any source is listed, so new sources are checked at once")
        void vaultsAreDiscoveredBeforeSourcesAreListedAndChecked() {
            // Arrange
            UUID vault = UUID.randomUUID();
            UUID source = UUID.randomUUID();
            when(sourceQueryService.listVaultIds()).thenReturn(List.of(vault));
            when(sourceQueryService.listSourceIds()).thenReturn(List.of(source));

            // Act
            scheduler.syncSources();

            // Assert
            InOrder order = inOrder(vaultDiscoveryService, sourceQueryService, sourceSyncService);
            order.verify(vaultDiscoveryService).discoverVault(vault);
            order.verify(sourceQueryService).listSourceIds();
            order.verify(sourceSyncService).syncSource(source);
        }

        @Test
        @DisplayName("Without vaults and sources nothing is discovered or checked")
        void nothingFollowed_discoversAndSyncsNothing() {
            // Arrange
            when(sourceQueryService.listVaultIds()).thenReturn(List.of());
            when(sourceQueryService.listSourceIds()).thenReturn(List.of());

            // Act
            scheduler.syncSources();

            // Assert
            verifyNoInteractions(vaultDiscoveryService, sourceSyncService);
        }
    }
}
