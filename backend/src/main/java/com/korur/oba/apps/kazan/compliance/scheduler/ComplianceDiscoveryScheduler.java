package com.korur.oba.apps.kazan.compliance.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.collector.ComplianceDiscoveryCollector;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.constant.scheduler.ComplianceDiscoverySchedulerLogConstant;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoverySyncService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

/**
 * Purpose:
 * Syncs the discovered compliance assets of every organization once a day, at 05:00 after the
 * 04:30 check has refreshed the Azure connections.
 *
 * Bigger picture:
 * Assets change slowly, so a daily run keeps the inventory complete; an admin can sync at any
 * time in between. It only decides when syncing happens and walks the organizations of each source; it reads no
 * provider and writes no row. It calls {@link ComplianceDiscoverySyncService#sync} once per
 * organization and source, one at a time, and catches each failure, so one organization cannot
 * stop the sync of the others.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class ComplianceDiscoveryScheduler {

    // Tags every log line of this scheduler with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDiscoveryScheduler.class);

    // One collector per discovered source; each names the organizations it is set up for.
    private final List<ComplianceDiscoveryCollector> collectors;

    // Runs one sync of one source for one organization.
    private final ComplianceDiscoverySyncService syncService;

    // Records each failed sync and the size of the daily run.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Syncs every available source of every organization, each on its own.
     *
     * Bigger picture:
     * Runs one sync after the other, so the providers are never asked for many organizations at
     * once. A failure is logged with its stack trace and counted, and the run goes on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Scheduled(cron = ComplianceDiscoveryConstant.SYNC_CRON_PROPERTY, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void syncAll() {
        int runs = 0;
        int failed = 0;
        // Walk every discovered source.
        for (ComplianceDiscoveryCollector collector : collectors) {
            List<UUID> organizationIds = collector.listAvailableOrganizationIds();
            // Sync the source for every organization it is set up for, one at a time.
            for (UUID organizationId : organizationIds) {
                runs++;
                try {
                    syncService.sync(organizationId, collector.source());
                } catch (RuntimeException exception) {
                    // A provider failure is already stored by the sync; what arrives here is
                    // unexpected, so it is logged with its stack trace and the next one runs.
                    failed++;
                    loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                            ComplianceDiscoverySchedulerLogConstant.SYNC_FAILED, exception, collector.source(),
                            organizationId);
                }
            }
        }
        // Log the run only when something ran, so a day without sources stays quiet.
        if (runs > 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER,
                    ComplianceDiscoverySchedulerLogConstant.SYNC_RUN_COMPLETED, runs, failed);
        }
    }
}
