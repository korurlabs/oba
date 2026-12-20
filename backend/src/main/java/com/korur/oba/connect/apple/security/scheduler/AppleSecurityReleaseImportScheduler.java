package com.korur.oba.connect.apple.security.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseImportService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

import static com.korur.oba.connect.apple.security.constant.scheduler.AppleSecurityReleaseImportSchedulerLogConstant.*;

/**
 * Imports Apple's macOS security releases once a day, so the CVEs a Mac's version leaves open are
 * known within a day of Apple publishing a fix. Every pod runs it; the import is safe to repeat and
 * its writes take an advisory lock, so a second pod stores nothing twice.
 */
@Component
@RequiredArgsConstructor
public class AppleSecurityReleaseImportScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleSecurityReleaseImportScheduler.class);

    private final AppleSecurityReleaseImportService importService;
    private final LoggingService loggingService;

    /**
     * Runs the import and logs how it ended.
     */
    @Scheduled(cron = AppleSecurityReleaseConstant.IMPORT_CRON_PROPERTY, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void importReleases() {
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, IMPORT_RUN_STARTED);
        try {
            importService.importReleases();
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, IMPORT_RUN_COMPLETED);
        } catch (ApplicationException exception) {
            // The failure was logged at error where it was thrown; the next run tries again.
            loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER, IMPORT_RUN_STOPPED, exception.getErrorCode());
        } catch (RuntimeException exception) {
            // Unexpected, so logged with its stack trace; the next run tries again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, IMPORT_RUN_FAILED, exception);
        }
    }
}
