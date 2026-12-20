package com.korur.oba.connect.apple.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConnectionCheckConstant;
import com.korur.oba.connect.apple.constant.scheduler.AppleConnectionCheckSchedulerLogConstant;
import com.korur.oba.connect.apple.service.AppleConnectionCheckService;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

/**
 * Purpose:
 * Checks every organization's Apple connection once a day, so an ended credential or a server token Apple
 * no longer accepts shows on the connection, and a credential about to end opens a ticket in time.
 *
 * Bigger picture:
 * It only decides when checking happens and walks the connections; it reads no credential and writes no
 * row. It calls {@link AppleConnectionCheckService#checkConnection} once per connection and catches each
 * connection's failure, so one broken row cannot stop the check of the others. Each check makes at most
 * one session and one account call, bounded by the client's timeouts, and never sleeps. Every instance
 * runs it: the result is stored under the row lock and an ending credential has at most one open ticket,
 * so a second run changes nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleConnectionCheckScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleConnectionCheckScheduler.class);

    private final AppleConnectionQueryService appleConnectionQueryService;
    private final AppleConnectionCheckService appleConnectionCheckService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Checks every connection, each on its own.
     */
    @Scheduled(cron = AppleConnectionCheckConstant.CHECK_CRON_PROPERTY, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void checkConnections() {
        // Every organization's connection, by ID.
        List<UUID> connectionIds = appleConnectionQueryService.listConnectionIds();
        // Record the start with how many there are.
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, AppleConnectionCheckSchedulerLogConstant.CHECK_RUN_STARTED,
                connectionIds.size());
        // Check each one; a failure of one is logged and the others are still checked.
        int failed = checkEachConnection(connectionIds);
        // Record how the run ended.
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER,
                AppleConnectionCheckSchedulerLogConstant.CHECK_RUN_COMPLETED, connectionIds.size(), failed);
    }

    private int checkEachConnection(List<UUID> connectionIds) {
        int failed = 0;
        for (UUID connectionId : connectionIds) {
            try {
                appleConnectionCheckService.checkConnection(connectionId);
            } catch (RuntimeException exception) {
                // rule-10-no-op -- reason: logged as an error with its stack trace for the alerting on error
                // logs; a scheduled job has no caller to rethrow to, the other connections must still be
                // checked, and the next daily run checks this one again.
                failed++;
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        AppleConnectionCheckSchedulerLogConstant.CHECK_CONNECTION_FAILED, exception, connectionId);
            }
        }
        return failed;
    }
}
