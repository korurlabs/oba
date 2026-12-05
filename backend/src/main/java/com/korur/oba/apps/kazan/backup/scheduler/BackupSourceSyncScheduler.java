package com.korur.oba.apps.kazan.backup.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.constant.scheduler.BackupSourceSyncSchedulerLogConstant;
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceSyncService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

/**
 * Syncs every backup source with Azure once an hour, so new backups and a stale or failing source
 * show up without anyone pressing Sync.
 *
 * It only decides when syncing happens and walks the sources; it reads no Azure data and writes
 * no row. It calls {@link BackupSourceSyncService#syncSource} once per source and catches each
 * source's failure, so one source with a broken row or an unexpected error cannot stop the sync of
 * the others.
 */
@Component
@RequiredArgsConstructor
public class BackupSourceSyncScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceSyncScheduler.class);

    private final BackupSourceQueryService sourceQueryService;
    private final BackupSourceSyncService sourceSyncService;
    private final LoggingService loggingService;

    /**
     * Syncs every source, each on its own.
     */
    @Scheduled(cron = BackupSourceConstant.SYNC_CRON_PROPERTY, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void syncSources() {
        List<UUID> sourceIds = sourceQueryService.listSourceIds();
        if (sourceIds.isEmpty()) {
            return;
        }

        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, BackupSourceSyncSchedulerLogConstant.SYNC_RUN_STARTED,
                sourceIds.size());

        int failed = 0;
        for (UUID sourceId : sourceIds) {
            try {
                sourceSyncService.syncSource(sourceId);
            } catch (RuntimeException exception) {
                // An Azure refusal is already stored by the sync; what arrives here is unexpected,
                // so it is logged with its stack trace and the next source is synced.
                failed++;
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        BackupSourceSyncSchedulerLogConstant.SYNC_SOURCE_FAILED, exception, sourceId);
            }
        }

        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, BackupSourceSyncSchedulerLogConstant.SYNC_RUN_COMPLETED,
                sourceIds.size(), failed);
    }
}
