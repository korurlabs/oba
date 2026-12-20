package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the repository queries of a Mac's check-in against the Flyway-migrated PostgreSQL schema: the
 * cancel and the two moves of a command queue, the voiding read of unpromoted enrollments and the
 * expiry of open enrollment requests.
 *
 * Bigger picture:
 * Each query changes rows by enrollment or serial number only, so each test also keeps a row of another
 * enrollment or organization and checks it stays as it was. Every test makes its own organizations.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class DeviceCheckInRepositoryIT extends ObaIntegrationTest {

    private static final List<DeviceCommandStatus> OPEN_STATUSES =
            List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT, DeviceCommandStatus.NOT_NOW);
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private DeviceCommandRepository deviceCommandRepository;

    @Autowired
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private Organization organization;
    private Device device;
    private DeviceEnrollment oldEnrollment;
    private DeviceEnrollment newEnrollment;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        device = saveDevice(organization);
        oldEnrollment = saveEnrollment(device, DeviceEnrollmentStatus.ACTIVE, null);
        newEnrollment = saveEnrollment(device, DeviceEnrollmentStatus.AUTHENTICATED, null);
    }

    private Device saveDevice(Organization owningOrganization) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
    }

    private DeviceEnrollment saveEnrollment(Device enrolledDevice, DeviceEnrollmentStatus status,
            UUID renewsEnrollmentId) {
        return deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(enrolledDevice.getOrganizationId())
                .deviceId(enrolledDevice.getId())
                .status(status)
                .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .identityCertificateNotAfter(Instant.parse("2027-12-20T00:00:00Z"))
                .attestedSerialNumber(enrolledDevice.getSerialNumber())
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .renewsEnrollmentId(renewsEnrollmentId)
                .build());
    }

    private DeviceCommand saveCommand(DeviceEnrollment enrollment, DeviceCommandRequestType requestType,
            DeviceCommandStatus status, Instant sentAt) {
        return deviceCommandRepository.saveAndFlush(DeviceCommand.builder()
                .organizationId(enrollment.getOrganizationId())
                .deviceId(enrollment.getDeviceId())
                .enrollmentId(enrollment.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(requestType)
                .status(status)
                .sentAt(sentAt)
                .payloadPlistEncrypted("encrypted-payload")
                .build());
    }

    private DeviceCommand reload(DeviceCommand command) {
        return deviceCommandRepository.findById(command.getId()).orElseThrow();
    }

    @Nested
    @DisplayName("cancelOpenCommands")
    class CancelOpenCommands {

        @Test
        @DisplayName("Cancels the open commands of the enrollment only, leaving answered ones and other enrollments")
        void cancelsOpenCommandsOfTheEnrollment() {
            DeviceCommand queued = saveCommand(oldEnrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.QUEUED, null);
            DeviceCommand notNow = saveCommand(oldEnrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.NOT_NOW, NOW);
            DeviceCommand acknowledged = saveCommand(oldEnrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.ACKNOWLEDGED, NOW);
            DeviceCommand otherEnrollment = saveCommand(newEnrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.QUEUED, null);

            Integer canceled = transactionTemplate.execute(status -> deviceCommandRepository.cancelOpenCommands(
                    oldEnrollment.getId(), OPEN_STATUSES, DeviceCommandStatus.CANCELED, NOW));

            assertEquals(2, canceled);
            assertEquals(DeviceCommandStatus.CANCELED, reload(queued).getStatus());
            assertEquals(NOW, reload(queued).getCompletedAt());
            assertEquals(DeviceCommandStatus.CANCELED, reload(notNow).getStatus());
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, reload(acknowledged).getStatus());
            assertEquals(DeviceCommandStatus.QUEUED, reload(otherEnrollment).getStatus());
        }
    }

    @Nested
    @DisplayName("moveOpenCommands")
    class MoveOpenCommands {

        @Test
        @DisplayName("Moves only the open commands of the given types to the new enrollment")
        void movesOpenCommandsOfTheTypes() {
            DeviceCommand lock = saveCommand(oldEnrollment, DeviceCommandRequestType.DEVICE_LOCK,
                    DeviceCommandStatus.SENT, NOW);
            DeviceCommand info = saveCommand(oldEnrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.QUEUED, null);
            DeviceCommand answeredErase = saveCommand(oldEnrollment, DeviceCommandRequestType.ERASE_DEVICE,
                    DeviceCommandStatus.ERROR, NOW);

            Integer moved = transactionTemplate.execute(status -> deviceCommandRepository.moveOpenCommands(
                    oldEnrollment.getId(), newEnrollment.getId(), OPEN_STATUSES,
                    List.of(DeviceCommandRequestType.DEVICE_LOCK, DeviceCommandRequestType.ERASE_DEVICE), NOW));

            assertEquals(1, moved);
            assertEquals(newEnrollment.getId(), reload(lock).getEnrollmentId());
            assertEquals(oldEnrollment.getId(), reload(info).getEnrollmentId());
            assertEquals(oldEnrollment.getId(), reload(answeredErase).getEnrollmentId());
        }
    }

    @Nested
    @DisplayName("moveRenewedCommands")
    class MoveRenewedCommands {

        @Test
        @DisplayName("Moves open commands and expired commands that were sent, never answered or unsent expired ones")
        void movesOpenAndSentExpiredCommands() {
            DeviceEnrollment renewal = saveEnrollment(device, DeviceEnrollmentStatus.PENDING, oldEnrollment.getId());
            DeviceCommand queued = saveCommand(oldEnrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.QUEUED, null);
            DeviceCommand sentExpired = saveCommand(oldEnrollment, DeviceCommandRequestType.REMOVE_PROFILE,
                    DeviceCommandStatus.EXPIRED, NOW);
            DeviceCommand unsentExpired = saveCommand(oldEnrollment, DeviceCommandRequestType.REMOVE_PROFILE,
                    DeviceCommandStatus.EXPIRED, null);
            DeviceCommand acknowledged = saveCommand(oldEnrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.ACKNOWLEDGED, NOW);

            Integer moved = transactionTemplate.execute(status -> deviceCommandRepository.moveRenewedCommands(
                    oldEnrollment.getId(), renewal.getId(), OPEN_STATUSES, DeviceCommandStatus.EXPIRED, NOW));

            assertEquals(2, moved);
            assertEquals(renewal.getId(), reload(queued).getEnrollmentId());
            assertEquals(renewal.getId(), reload(sentExpired).getEnrollmentId());
            assertEquals(oldEnrollment.getId(), reload(unsentExpired).getEnrollmentId());
            assertEquals(oldEnrollment.getId(), reload(acknowledged).getEnrollmentId());
        }
    }

    @Nested
    @DisplayName("findByDeviceIdAndOrganizationIdAndStatusIn")
    class FindByStatusIn {

        @Test
        @DisplayName("Finds the device's enrollments in the statuses, never another organization's")
        void findsEnrollmentsInTheStatuses() {
            DeviceEnrollment pending = saveEnrollment(device, DeviceEnrollmentStatus.PENDING, null);
            Organization otherOrganization = createOrganization();

            List<DeviceEnrollment> found = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatusIn(
                    device.getId(), organization.getId(),
                    List.of(DeviceEnrollmentStatus.PENDING, DeviceEnrollmentStatus.AUTHENTICATED));
            List<DeviceEnrollment> foreign = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatusIn(
                    device.getId(), otherOrganization.getId(),
                    List.of(DeviceEnrollmentStatus.PENDING, DeviceEnrollmentStatus.AUTHENTICATED));

            assertEquals(2, found.size());
            List<UUID> foundIds = List.of(found.get(0).getId(), found.get(1).getId());
            assertTrue(foundIds.contains(pending.getId()) && foundIds.contains(newEnrollment.getId()));
            assertEquals(0, foreign.size());
        }

        @Test
        @DisplayName("An INACTIVE enrollment with a reason can be written for a voided row")
        void writesVoidedEnrollment() {
            newEnrollment.setStatus(DeviceEnrollmentStatus.INACTIVE);
            newEnrollment.setDeactivationReason(DeviceDeactivationReason.VOIDED);
            newEnrollment.setDeactivatedAt(NOW);

            deviceEnrollmentRepository.saveAndFlush(newEnrollment);

            assertEquals(DeviceDeactivationReason.VOIDED,
                    deviceEnrollmentRepository.findById(newEnrollment.getId()).orElseThrow().getDeactivationReason());
        }
    }

    @Nested
    @DisplayName("expireOpenRequests")
    class ExpireOpenRequests {

        private DeviceEnrollmentRequest saveRequest(Organization owningOrganization, String serialNumber,
                Instant usedAt) {
            return deviceEnrollmentRequestRepository.saveAndFlush(DeviceEnrollmentRequest.builder()
                    .organizationId(owningOrganization.getId())
                    .clientIdentifierSha256(UUID.randomUUID().toString().replace("-", "")
                            + UUID.randomUUID().toString().replace("-", ""))
                    .serialNumber(serialNumber)
                    .expiresAt(NOW.plus(1, ChronoUnit.HOURS))
                    .usedAt(usedAt)
                    .build());
        }

        @Test
        @DisplayName("Ends the open requests of the serial in the organization only")
        void expiresOpenRequestsOfTheSerial() {
            Organization otherOrganization = createOrganization();
            DeviceEnrollmentRequest open = saveRequest(organization, device.getSerialNumber(), null);
            DeviceEnrollmentRequest used = saveRequest(organization, device.getSerialNumber(), NOW);
            DeviceEnrollmentRequest foreign = saveRequest(otherOrganization, device.getSerialNumber(), null);

            Integer expired = transactionTemplate.execute(status -> deviceEnrollmentRequestRepository
                    .expireOpenRequests(organization.getId(), device.getSerialNumber(), NOW));

            assertEquals(1, expired);
            Timestamp openExpiry = jdbcTemplate.queryForObject(
                    "SELECT expires_at FROM shrine.device_enrollment_requests WHERE id = ?", Timestamp.class,
                    open.getId());
            assertEquals(NOW, openExpiry.toInstant());
            assertEquals(NOW.plus(1, ChronoUnit.HOURS),
                    deviceEnrollmentRequestRepository.findById(used.getId()).orElseThrow().getExpiresAt());
            assertEquals(NOW.plus(1, ChronoUnit.HOURS),
                    deviceEnrollmentRequestRepository.findById(foreign.getId()).orElseThrow().getExpiresAt());
            assertNull(deviceEnrollmentRequestRepository.findById(open.getId()).orElseThrow().getUsedAt());
        }
    }
}
