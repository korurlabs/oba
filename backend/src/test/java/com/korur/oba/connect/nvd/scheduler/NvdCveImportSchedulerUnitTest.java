package com.korur.oba.connect.nvd.scheduler;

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
import com.korur.oba.connect.nvd.helper.NvdErrorTranslator;
import com.korur.oba.connect.nvd.constant.scheduler.NvdCveImportSchedulerLogConstant;
import com.korur.oba.connect.nvd.service.NvdCveImportService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins that a failed import never escapes the scheduler thread and is always logged.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Scheduling the NVD CVE import")
class NvdCveImportSchedulerUnitTest {

    @Mock
    private NvdCveImportService importService;

    @Mock
    private LoggingService loggingService;

    private NvdCveImportScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new NvdCveImportScheduler(importService, loggingService);
    }

    @Nested
    @DisplayName("Running the import")
    class ImportReleases {

        @Test
        @DisplayName("A failure of NVD is logged with its code and the scheduler goes on")
        void nvdFails_isLoggedWithItsCode() {
            // Arrange: NVD cannot be reached.
            doThrow(NvdErrorTranslator.unreachable()).when(importService).importCves();

            // Act and Assert: the run ends quietly and names the code.
            assertThatCode(() -> scheduler.importCves()).doesNotThrowAnyException();
            verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.SCHEDULER),
                    eq(NvdCveImportSchedulerLogConstant.IMPORT_RUN_STOPPED), eq("NVD_UPS_001"));
        }

        @Test
        @DisplayName("An unexpected failure is logged with its stack trace and the scheduler goes on")
        void unexpectedFailure_isLoggedAsError() {
            // Arrange: the import fails unexpectedly.
            IllegalStateException failure = new IllegalStateException("database down");
            doThrow(failure).when(importService).importCves();

            // Act and Assert: the run ends quietly and logs the exception.
            assertThatCode(() -> scheduler.importCves()).doesNotThrowAnyException();
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SCHEDULER),
                    eq(NvdCveImportSchedulerLogConstant.IMPORT_RUN_FAILED), eq(failure));
        }
    }
}
