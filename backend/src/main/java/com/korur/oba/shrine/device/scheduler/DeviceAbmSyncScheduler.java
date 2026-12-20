package com.korur.oba.shrine.device.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.constant.DeviceAbmConstant;
import com.korur.oba.shrine.device.constant.scheduler.DeviceAbmSyncSchedulerLogConstant;
import com.korur.oba.shrine.device.service.DeviceAbmSyncService;

/**
 * Purpose:
 * Syncs every Apple connection that holds an unexpired Apple Business server token, every quarter hour.
 *
 * Bigger picture:
 * It only decides when the sync runs and walks the connections; {@link DeviceAbmSyncService} does the
 * work. Each connection's failure is caught, so one connection cannot stop the others. The backend runs
 * one replica and Spring starts a run of this job only after the previous one ended, so no lock is
 * needed; a run repeated over the same data changes nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class DeviceAbmSyncScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceAbmSyncScheduler.class);

    private final AppleConnectionQueryService appleConnectionQueryService;
    private final DeviceAbmSyncService deviceAbmSyncService;
    private final LoggingService loggingService;

    /**
     * Syncs every connection with a usable server token, one after the other.
     */
    @Scheduled(cron = DeviceAbmConstant.SYNC_CRON, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void syncConnections() {
        // The connections Apple can be read for.
        List<UUID> connectionIds = appleConnectionQueryService.listAbmSyncConnectionIds();
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, DeviceAbmSyncSchedulerLogConstant.SYNC_RUN_STARTED,
                connectionIds.size());
        // Each connection on its own, so one failure stops no other.
        int failed = syncEachConnection(connectionIds);
        // Record how the run ended.
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, DeviceAbmSyncSchedulerLogConstant.SYNC_RUN_COMPLETED,
                connectionIds.size(), failed);
    }

    private int syncEachConnection(List<UUID> connectionIds) {
        int failed = 0;
        for (UUID connectionId : connectionIds) {
            try {
                deviceAbmSyncService.syncConnection(connectionId);
            } catch (RuntimeException exception) {
                // Apple's failures are stored by the sync; what arrives here is unexpected, such as an
                // unreadable stored token or a database error, so it is logged with its stack trace.
                failed = failed + 1;
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        DeviceAbmSyncSchedulerLogConstant.SYNC_CONNECTION_FAILED, exception, connectionId);
            }
        }
        return failed;
    }
}
