package com.korur.oba.connect.apple.security.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

// 4. Internal
import com.korur.oba.connect.apple.helper.AppleErrorTranslator;
import com.korur.oba.connect.apple.security.constant.scheduler.AppleSecurityReleaseImportSchedulerLogConstant;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseImportService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins that a failed import never escapes the scheduler thread and is always logged.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Scheduling the Apple security release import")
class AppleSecurityReleaseImportSchedulerUnitTest {

    @Mock
    private AppleSecurityReleaseImportService importService;

    @Mock
    private LoggingService loggingService;

    private AppleSecurityReleaseImportScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new AppleSecurityReleaseImportScheduler(importService, loggingService);
    }

    @Nested
    @DisplayName("Running the daily import")
    class ImportReleases {

        @Test
        @DisplayName("A failure of Apple is logged with its code and the scheduler goes on")
        void appleFails_isLoggedWithItsCode() {
            // Arrange: Apple cannot be reached.
            doThrow(AppleErrorTranslator.unreachable()).when(importService).importReleases();

            // Act and Assert: the run ends quietly and names the code.
            assertThatCode(() -> scheduler.importReleases()).doesNotThrowAnyException();
            verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.SCHEDULER),
                    eq(AppleSecurityReleaseImportSchedulerLogConstant.IMPORT_RUN_STOPPED), eq("APL_UPS_001"));
        }

        @Test
        @DisplayName("An unexpected failure is logged with its stack trace and the scheduler goes on")
        void unexpectedFailure_isLoggedAsError() {
            // Arrange: the import fails unexpectedly.
            IllegalStateException failure = new IllegalStateException("database down");
            doThrow(failure).when(importService).importReleases();

            // Act and Assert: the run ends quietly and logs the exception.
            assertThatCode(() -> scheduler.importReleases()).doesNotThrowAnyException();
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SCHEDULER),
                    eq(AppleSecurityReleaseImportSchedulerLogConstant.IMPORT_RUN_FAILED), eq(failure));
        }
    }
}
