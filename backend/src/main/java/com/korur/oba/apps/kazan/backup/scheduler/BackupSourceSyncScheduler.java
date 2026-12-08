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
import com.korur.oba.apps.kazan.backup.service.BackupVaultDiscoveryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

/**
 * Once an hour discovers the new storage accounts of every followed backup vault, then checks every
 * backup source with Azure, so new backups, new storage accounts and a source that needs attention
 * show up without anyone pressing Check.
 *
 * It only decides when this happens and walks the vaults and sources; it reads no Azure data and
 * writes no row. It calls {@link BackupVaultDiscoveryService#discoverVault} once per vault and
 * {@link BackupSourceSyncService#syncSource} once per source and catches each failure, so one broken
 * row or unexpected error cannot stop the others.
 */
@Component
@RequiredArgsConstructor
public class BackupSourceSyncScheduler {

    // Tags every log line of this scheduler with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceSyncScheduler.class);

    // Lists the followed vaults and the sources.
    private final BackupSourceQueryService sourceQueryService;

    // Discovers the new storage accounts of each vault.
    private final BackupVaultDiscoveryService vaultDiscoveryService;

    // Checks each source with Azure.
    private final BackupSourceSyncService sourceSyncService;

    // Records each run and each unexpected failure.
    private final LoggingService loggingService;

    /**
     * Discovers the new storage accounts of every followed vault, then checks every source, each on its own.
     *
     * Step 1 - Discover the vaults:
     * Each vault is read first, so a storage account a vault started backing up since the last hour is checked in
     * this same run.
     *
     * Step 2 - Check the sources:
     * Every source is checked, the new ones included.
     *
     * Each vault and each source is caught on its own, so one broken row or unexpected error cannot stop the
     * others.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     */
    @Scheduled(cron = BackupSourceConstant.SYNC_CRON_PROPERTY, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void syncSources() {
        // Record that the hourly run starts, also when there is nothing to check.
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, BackupSourceSyncSchedulerLogConstant.SYNC_RUN_STARTED);
        // Every vault any organization follows.
        List<UUID> vaultsFollowed = sourceQueryService.listVaultIds();
        // Add the storage accounts each vault started backing up; count the vaults that failed unexpectedly.
        int vaultFailures = discoverEveryVault(vaultsFollowed);
        // Every source of every organization, the ones just added included.
        List<UUID> sourcesFollowed = sourceQueryService.listSourceIds();
        // Check each source with Azure; count the sources that failed unexpectedly.
        int sourceFailures = syncEverySource(sourcesFollowed);
        // Record how many vaults and sources the run handled and how many failed.
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, BackupSourceSyncSchedulerLogConstant.SYNC_RUN_COMPLETED,
                vaultsFollowed.size(), vaultFailures, sourcesFollowed.size(), sourceFailures);
    }

    /**
     * Purpose:
     * Discovers every followed vault on its own.
     *
     * Bigger picture:
     * An Azure refusal is already stored on the vault by the discovery; what arrives here is unexpected, such as a
     * vault whose last source was removed meanwhile, so it is logged with its stack trace and the next vault is
     * read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vaultsFollowed the vaults to discover
     * @return how many vaults failed unexpectedly
     */
    private int discoverEveryVault(List<UUID> vaultsFollowed) {
        int vaultFailures = 0;
        // Discover every vault, each in its own try.
        for (UUID vaultId : vaultsFollowed) {
            try {
                vaultDiscoveryService.discoverVault(vaultId);
            } catch (RuntimeException exception) {
                // Logged with its stack trace; the next vault is still read.
                vaultFailures++;
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        BackupSourceSyncSchedulerLogConstant.SYNC_VAULT_FAILED, exception, vaultId);
            }
        }
        return vaultFailures;
    }

    /**
     * Purpose:
     * Checks every source on its own.
     *
     * Bigger picture:
     * An Azure refusal is already stored on the source by the check; what arrives here is unexpected, so it is
     * logged with its stack trace and the next source is checked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param sourcesFollowed the sources to check
     * @return how many sources failed unexpectedly
     */
    private int syncEverySource(List<UUID> sourcesFollowed) {
        int sourceFailures = 0;
        // Check every source, each in its own try.
        for (UUID sourceId : sourcesFollowed) {
            try {
                sourceSyncService.syncSource(sourceId);
            } catch (RuntimeException exception) {
                // Logged with its stack trace; the next source is still checked.
                sourceFailures++;
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        BackupSourceSyncSchedulerLogConstant.SYNC_SOURCE_FAILED, exception, sourceId);
            }
        }
        return sourceFailures;
    }
}
