package com.korur.oba.apps.kazan.backup.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceSyncService;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class BackupSourceSyncSchedulerUnitTest {

    @Mock
    private BackupSourceQueryService sourceQueryService;

    @Mock
    private BackupSourceSyncService sourceSyncService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private BackupSourceSyncScheduler scheduler;

    @Test
    void oneSourceFails_theOthersAreStillSynced() {
        UUID first = UUID.randomUUID();
        UUID broken = UUID.randomUUID();
        UUID last = UUID.randomUUID();
        when(sourceQueryService.listSourceIds()).thenReturn(List.of(first, broken, last));
        doThrow(new IllegalStateException("broken row")).when(sourceSyncService).syncSource(broken);

        scheduler.syncSources();

        verify(sourceSyncService).syncSource(first);
        verify(sourceSyncService).syncSource(broken);
        verify(sourceSyncService).syncSource(last);
    }

    @Test
    void noSource_syncsNothing() {
        when(sourceQueryService.listSourceIds()).thenReturn(List.of());

        scheduler.syncSources();

        verifyNoInteractions(sourceSyncService);
    }
}
