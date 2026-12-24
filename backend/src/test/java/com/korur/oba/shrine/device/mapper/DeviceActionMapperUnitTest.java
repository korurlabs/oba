package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.helper.DeviceHelper;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The response, audit values and OWNER email of a lock or erase, none of which carries the PIN, and the
 * audit values of a retirement.
 */
@DisplayName("Lock and erase mapper")
class DeviceActionMapperUnitTest {

    private final DeviceActionMapper mapper = new DeviceActionMapper(
            new DeviceHelper(mock(LoggingService.class)));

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

    @Nested
    @DisplayName("toActionRequestedEmail")
    class ToActionRequestedEmail {

        @Test
        @DisplayName("The email goes to one OWNER through the owner-email event and names the requester and the Mac")
        void namedMac_isMailedWithRequesterAndSerial() {
            // Arrange
            Device device = aDevice();
            device.setName("Finance MacBook");
            User actor = User.builder().id(UUID.randomUUID()).email("requester@example.com").build();

            // Act
            OutboxCreateDTO event = mapper.toActionRequestedEmail("owner@example.com", actor, device,
                    EmailTemplateType.DEVICE_ERASE_REQUESTED);

            // Assert
            assertThat(event.outboxEventType()).isEqualTo(OutboxEventType.ULAK_DEVICE_OWNER_EMAIL);
            assertThat(event.connectOutboxSystem()).isEqualTo(ConnectOutboxSystem.NOTIFICATION);
            EmailRequest email = (EmailRequest) event.payload();
            assertThat(email.recipients()).containsExactly("owner@example.com");
            assertThat(email.emailTemplateType()).isEqualTo(EmailTemplateType.DEVICE_ERASE_REQUESTED);
            assertThat(email.variables()).containsOnly(Map.entry("requestedBy", "requester@example.com"),
                    Map.entry("deviceName", "Finance MacBook"), Map.entry("serialNumber", "C02XK1ABJGH5"));
        }

        @Test
        @DisplayName("A Mac that never reported a name is named by its serial")
        void unnamedMac_isNamedBySerial() {
            // Arrange
            User actor = User.builder().id(UUID.randomUUID()).email("requester@example.com").build();

            // Act
            OutboxCreateDTO event = mapper.toActionRequestedEmail("owner@example.com", actor, aDevice(),
                    EmailTemplateType.DEVICE_LOCK_REQUESTED);

            // Assert
            EmailRequest email = (EmailRequest) event.payload();
            assertThat(email.variables()).containsEntry("deviceName", "C02XK1ABJGH5");
        }
    }

    @Nested
    @DisplayName("Recording who used a retired Mac last")
    class ToRetirementOldValues {

        @Test
        @DisplayName("The old values name the owner whose link the retirement ends")
        void ownedMac_namesOwner() {
            // Arrange: a Mac owned by a leaver.
            UUID leaverId = UUID.randomUUID();
            Device device = aDevice();
            device.setOwnerUserId(leaverId);

            // Act
            Map<String, Object> values = mapper.toRetirementOldValues(device);

            // Assert: only the owner is recorded.
            assertThat(values).containsExactly(Map.entry("ownerUserId", leaverId));
        }

        @Test
        @DisplayName("A Mac without an owner records an empty owner")
        void unownedMac_recordsNoOwner() {
            // Act: a Mac nobody owns.
            Map<String, Object> values = mapper.toRetirementOldValues(aDevice());

            // Assert: the owner key is there with no value.
            assertThat(values).containsEntry("ownerUserId", null).hasSize(1);
        }
    }
}
