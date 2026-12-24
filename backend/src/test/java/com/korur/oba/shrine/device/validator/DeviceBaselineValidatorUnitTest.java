package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Purpose:
 * Pins the version check of a device baseline change: the stored row's version, or 0 for the defaults.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device baseline rules")
class DeviceBaselineValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DeviceBaselineValidator(loggingService);
    }

    private static Optional<DeviceBaseline> aRowAtVersion(long version) {
        return Optional.of(DeviceBaseline.builder().version(version).build());
    }

    @Nested
    @DisplayName("Refusing a change made from an older copy")
    class EnsureVersion {

        @Test
        @DisplayName("A change based on the stored row's version passes")
        void storedVersion_passes() {
            // Act and Assert: the client read version 3, which is stored.
            assertThatCode(() -> validator.ensureVersion(organizationId, aRowAtVersion(3L), 3L))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A change based on the defaults passes while the organization has no row")
        void defaultsWithoutRow_pass() {
            // Act and Assert: the client read the defaults, version 0, and no row exists.
            assertThatCode(() -> validator.ensureVersion(organizationId, Optional.empty(), 0L))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A change based on an older version answers 409 DEV_STA_005")
        void olderVersion_answersConflict() {
            // Act and Assert: the client read version 2, the row is at 3.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, aRowAtVersion(3L), 2L))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.STA_DEVICE_BASELINE_VERSION_OUTDATED.getCode());
        }

        @Test
        @DisplayName("A change based on the defaults answers 409 DEV_STA_005 once another owner stored the first row")
        void defaultsAfterFirstRow_answersConflict() {
            // Act and Assert: the client read the defaults, version 0, but a new row starts at version 1.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId,
                    Optional.of(DeviceBaseline.builder().build()), 0L))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.STA_DEVICE_BASELINE_VERSION_OUTDATED.getCode());
        }

        @Test
        @DisplayName("A change based on a version while the organization has no row answers 409 DEV_STA_005")
        void versionWithoutRow_answersConflict() {
            // Act and Assert: the client sent version 2, but the organization follows the defaults.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, Optional.empty(), 2L))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.STA_DEVICE_BASELINE_VERSION_OUTDATED.getCode());
        }
    }
}
