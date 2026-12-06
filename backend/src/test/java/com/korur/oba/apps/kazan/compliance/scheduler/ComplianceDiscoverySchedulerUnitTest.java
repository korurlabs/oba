package com.korur.oba.apps.kazan.compliance.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.collector.ComplianceDiscoveryCollector;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoverySyncService;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ComplianceDiscoverySchedulerUnitTest {

    private final ComplianceDiscoveryCollector azure = mock(ComplianceDiscoveryCollector.class);
    private final ComplianceDiscoveryCollector github = mock(ComplianceDiscoveryCollector.class);
    private final ComplianceDiscoverySyncService syncService = mock(ComplianceDiscoverySyncService.class);
    private final ComplianceDiscoveryScheduler scheduler =
            new ComplianceDiscoveryScheduler(List.of(azure, github), syncService, mock(LoggingService.class));

    @Test
    void syncAll_syncsEveryAvailableOrganizationOfEverySource() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(azure.source()).thenReturn(ComplianceAssetSource.AZURE);
        when(github.source()).thenReturn(ComplianceAssetSource.GITHUB);
        when(azure.listAvailableOrganizationIds()).thenReturn(List.of(first, second));
        when(github.listAvailableOrganizationIds()).thenReturn(List.of(first));

        scheduler.syncAll();

        verify(syncService).sync(first, ComplianceAssetSource.AZURE);
        verify(syncService).sync(second, ComplianceAssetSource.AZURE);
        verify(syncService).sync(first, ComplianceAssetSource.GITHUB);
        verify(syncService, never()).sync(second, ComplianceAssetSource.GITHUB);
    }

    @Test
    void syncAll_oneFailure_goesOnWithTheNext() {
        UUID failing = UUID.randomUUID();
        UUID next = UUID.randomUUID();
        when(azure.source()).thenReturn(ComplianceAssetSource.AZURE);
        when(github.source()).thenReturn(ComplianceAssetSource.GITHUB);
        when(azure.listAvailableOrganizationIds()).thenReturn(List.of(failing, next));
        when(github.listAvailableOrganizationIds()).thenReturn(List.of(failing));
        when(syncService.sync(failing, ComplianceAssetSource.AZURE)).thenThrow(new IllegalStateException("boom"));

        scheduler.syncAll();

        verify(syncService).sync(next, ComplianceAssetSource.AZURE);
        verify(syncService).sync(failing, ComplianceAssetSource.GITHUB);
    }

    @Test
    void syncAll_noOrganization_syncsNothing() {
        when(azure.listAvailableOrganizationIds()).thenReturn(List.of());
        when(github.listAvailableOrganizationIds()).thenReturn(List.of());

        scheduler.syncAll();

        verifyNoInteractions(syncService);
    }
}
