package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;

/**
 * The response and audit values of a lock or erase, neither of which carries the PIN.
 */
@DisplayName("Lock and erase mapper")
class DeviceActionMapperUnitTest {

    private final DeviceActionMapper mapper = new DeviceActionMapper();

    private Device aDevice() {
        return Device.builder().id(UUID.randomUUID()).serialNumber("C02XK1ABJGH5").build();
    }

    private DeviceCommand aLock() {
        return DeviceCommand.builder()
                .commandUuid(UUID.randomUUID())
                .requestType(DeviceCommandRequestType.DEVICE_LOCK)
                .status(DeviceCommandStatus.QUEUED)
                .lockPinEncrypted("encrypted-pin-that-must-never-be-shown")
                .deadlineAt(Instant.parse("2026-12-28T09:30:00Z"))
                .build();
    }

    @Nested
    @DisplayName("toResponse")
    class ToResponse {

        @Test
        @DisplayName("The response names the device and the queued command, never the PIN")
        void queuedLock_isMappedWithoutPin() {
            // Arrange
            Device device = aDevice();
            DeviceCommand command = aLock();

            // Act
            DeviceActionResponse response = mapper.toResponse(device, command);

            // Assert
            assertThat(response.deviceId()).isEqualTo(device.getId());
            assertThat(response.serialNumber()).isEqualTo("C02XK1ABJGH5");
            assertThat(response.commandUuid()).isEqualTo(command.getCommandUuid());
            assertThat(response.requestType()).isEqualTo(DeviceCommandRequestType.DEVICE_LOCK);
            assertThat(response.status()).isEqualTo(DeviceCommandStatus.QUEUED);
            assertThat(response.deadlineAt()).isEqualTo(command.getDeadlineAt());
            assertThat(response.toString()).doesNotContain("encrypted-pin");
        }
    }

    @Nested
    @DisplayName("toAuditValues")
    class ToAuditValues {

        @Test
        @DisplayName("The audit values hold the serial, the CommandUUID and the reason, never the PIN")
        void queuedLock_auditsSerialCommandAndReason() {
            // Arrange
            DeviceCommand command = aLock();

            // Act
            Map<String, Object> values = mapper.toAuditValues(aDevice(), command, "Reported stolen");

            // Assert
            assertThat(values).containsOnlyKeys("serialNumber", "commandUuid", "reason");
            assertThat(values).containsEntry("serialNumber", "C02XK1ABJGH5")
                    .containsEntry("commandUuid", command.getCommandUuid())
                    .containsEntry("reason", "Reported stolen");
        }
    }
}
