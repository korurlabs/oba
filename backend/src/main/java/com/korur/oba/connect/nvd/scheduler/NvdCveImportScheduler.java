package com.korur.oba.connect.nvd.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.nvd.constant.NvdConstant;
import com.korur.oba.connect.nvd.service.NvdCveImportService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;

import static com.korur.oba.connect.nvd.constant.scheduler.NvdCveImportSchedulerLogConstant.*;

/**
 * Imports the CVEs of the mapped applications from NVD every six hours, so a CVE NVD publishes or
 * changes is known within a quarter of a day. Every pod runs it; the import is safe to repeat and its
 * writes take an advisory lock, so a second pod stores nothing twice.
 */
@Component
@RequiredArgsConstructor
public class NvdCveImportScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(NvdCveImportScheduler.class);

    private final NvdCveImportService importService;
    private final LoggingService loggingService;

    /**
     * Runs the import and logs how it ended.
     */
    @Scheduled(cron = NvdConstant.IMPORT_CRON_PROPERTY, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void importCves() {
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, IMPORT_RUN_STARTED);
        try {
            importService.importCves();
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
