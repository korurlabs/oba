package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;

/**
 * Purpose:
 * Pins what the device baseline mapper builds: the effective baseline and the admin API response.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping the device baseline")
class DeviceBaselineMapperUnitTest {

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new DeviceBaselineMapper(loggingService);
    }

    @Nested
    @DisplayName("Building the effective baseline from the organization's row")
    class ToEntry {

        @Test
        @DisplayName("Every field comes from the row, which is not the defaults")
        void row_givesEveryField() {
            // Arrange: an organization's own baseline.
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(UUID.randomUUID())
                    .fileVaultRequired(true)
                    .firewallEnabled(false)
                    .screenLockSeconds(120)
                    .minimumPasswordLength(20)
                    .updateDeadlineDays(3)
                    .minimumMacosVersion("15.0.1")
                    .build();

            // Act: the row is mapped.
            DeviceBaselineEntry baseline = mapper.toEntry(row);

            // Assert: the entry repeats the row.
            assertThat(baseline).isEqualTo(new DeviceBaselineEntry(true, false, 120, 20, 3, "15.0.1", false));
        }
    }

    @Nested
    @DisplayName("Building the defaults")
    class ToDefaultEntry {

        @Test
        @DisplayName("The defaults are a safe fleet and say that they are the defaults")
        void defaults_areSafe() {
            // Act: the defaults are built.
            DeviceBaselineEntry baseline = mapper.toDefaultEntry();

            // Assert: FileVault and firewall on, five minutes, twelve characters, two weeks, macOS 14.
            assertThat(baseline).isEqualTo(new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true));
        }
    }

    @Nested
    @DisplayName("Building the Policy tab answer")
    class ToResponse {

        @Test
        @DisplayName("The answer repeats every setting and whether the defaults apply")
        void entry_givesEveryField() {
            // Act: an organization's own baseline is mapped.
            DeviceBaselineResponse baseline = mapper.toResponse(
                    new DeviceBaselineEntry(false, true, 900, 8, 30, "13.6", false));

            // Assert: every field is carried over.
            assertThat(baseline).isEqualTo(new DeviceBaselineResponse(false, true, 900, 8, 30, "13.6", false));
        }
    }
}
