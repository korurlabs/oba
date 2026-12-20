package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.dto.DevicePushTarget;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Pins what the command history read answers: the device's commands in the order the store gives
 * them, and nothing for a device of another organization.
 *
 * Bigger picture:
 * The device page shows this history; a foreign device id must never reveal another tenant's
 * commands.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading device command history")
class DeviceCommandQueryServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The Mac whose history is read.
    private final UUID deviceId = UUID.randomUUID();

    // Answers the device.
    @Mock
    private DeviceRepository deviceRepository;

    // Answers the enrollment a push targets; not read by the history.
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Answers the commands.
    @Mock
    private DeviceCommandRepository deviceCommandRepository;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private DeviceCommandQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real validator over the mocked repositories.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                loggingService);
        service = new DeviceCommandQueryServiceImpl(deviceCommandRepository, deviceEnrollmentRepository,
                deviceValidator, loggingService);
    }

    /**
     * Purpose:
     * Reading the command history of a device.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Reading the command history of a Mac")
    class GetCommandHistory {

        /**
         * Purpose:
         * The history of a device of the organization is answered newest first, as stored.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The commands of a device of the organization are answered newest first")
        void deviceOfTheOrganization_answersItsCommandsNewestFirst() {
            // Arrange
            // The device belongs to the organization and has two commands, the newer first.
            when(deviceRepository.findByIdAndOrganizationId(deviceId, organizationId))
                    .thenReturn(Optional.of(Device.builder().id(deviceId).organizationId(organizationId).build()));
            DeviceCommand newer = DeviceCommand.builder().id(UUID.randomUUID()).build();
            DeviceCommand older = DeviceCommand.builder().id(UUID.randomUUID()).build();
            when(deviceCommandRepository.findByDeviceIdAndOrganizationIdOrderByCreatedAtDescIdDesc(deviceId,
                    organizationId)).thenReturn(List.of(newer, older));

            // Act: the history is read.
            List<DeviceCommand> commandHistory = service.getCommandHistory(organizationId, deviceId);

            // Assert: both commands come back in the same order.
            assertThat(commandHistory).containsExactly(newer, older);
        }

        /**
         * Purpose:
         * A device of another organization reads as missing and its commands are never read.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device of another organization is refused as not found")
        void deviceOfAnotherOrganization_isRefusedAsNotFound() {
            // Arrange: the organization has no device with the id.
            when(deviceRepository.findByIdAndOrganizationId(deviceId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the read is refused as a missing device.
            assertThatThrownBy(() -> service.getCommandHistory(organizationId, deviceId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionDomainDeviceError.NOT_DEVICE_FOUND.getCode());
            // Assert: no command was read.
            verifyNoInteractions(deviceCommandRepository);
        }
    }

    /**
     * Purpose:
     * An enrollment of the device in the organization with the given status, token and magic.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param status    the enrollment status
     * @param pushToken the push token, or null before the first TokenUpdate
     * @param pushMagic the push magic, or null before the first TokenUpdate
     * @return the enrollment
     */
    private DeviceEnrollment anEnrollment(DeviceEnrollmentStatus status, String pushToken, String pushMagic) {
        return DeviceEnrollment.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .deviceId(deviceId)
                .status(status)
                .pushToken(pushToken)
                .pushMagic(pushMagic)
                .build();
    }

    /**
     * Purpose:
     * Reading what a push to an enrollment needs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Reading the push target of an enrollment")
    class FindPushTarget {

        @Test
        @DisplayName("An ACTIVE enrollment with a token and magic is a push target")
        void activeEnrollmentWithToken_isAPushTarget() {
            // Arrange
            DeviceEnrollment enrollment = anEnrollment(DeviceEnrollmentStatus.ACTIVE, "token-of-the-mac",
                    "magic-of-the-mac");
            when(deviceEnrollmentRepository.findByIdAndOrganizationId(enrollment.getId(), organizationId))
                    .thenReturn(Optional.of(enrollment));

            // Act
            Optional<DevicePushTarget> pushTarget = service.findPushTarget(organizationId, enrollment.getId());

            // Assert
            assertThat(pushTarget).contains(new DevicePushTarget(enrollment.getId(), "token-of-the-mac",
                    "magic-of-the-mac"));
            assertThat(pushTarget.orElseThrow().toString()).doesNotContain("token-of-the-mac", "magic-of-the-mac");
        }

        @Test
        @DisplayName("An enrollment that is no longer ACTIVE is not pushed")
        void inactiveEnrollment_isNoPushTarget() {
            // Arrange
            DeviceEnrollment enrollment = anEnrollment(DeviceEnrollmentStatus.INACTIVE, "token-of-the-mac",
                    "magic-of-the-mac");
            when(deviceEnrollmentRepository.findByIdAndOrganizationId(enrollment.getId(), organizationId))
                    .thenReturn(Optional.of(enrollment));

            // Act and Assert
            assertThat(service.findPushTarget(organizationId, enrollment.getId())).isEmpty();
        }

        @Test
        @DisplayName("An ACTIVE enrollment whose token was cleared is not pushed")
        void activeEnrollmentWithoutToken_isNoPushTarget() {
            // Arrange
            DeviceEnrollment enrollment = anEnrollment(DeviceEnrollmentStatus.ACTIVE, null, "magic-of-the-mac");
            when(deviceEnrollmentRepository.findByIdAndOrganizationId(enrollment.getId(), organizationId))
                    .thenReturn(Optional.of(enrollment));

            // Act and Assert
            assertThat(service.findPushTarget(organizationId, enrollment.getId())).isEmpty();
        }

        @Test
        @DisplayName("An enrollment of another organization reads as missing")
        void enrollmentOfAnotherOrganization_isNoPushTarget() {
            // Arrange: the organization has no enrollment with the id.
            UUID enrollmentId = UUID.randomUUID();
            when(deviceEnrollmentRepository.findByIdAndOrganizationId(enrollmentId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThat(service.findPushTarget(organizationId, enrollmentId)).isEmpty();
        }
    }
}
