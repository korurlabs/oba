package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the device command table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * What these tests protect lives in the database: the global uniqueness of the CommandUUID a Mac
 * answers with, the composite foreign key that keeps a command on an enrollment of its own device and
 * organization, the native enums and the cascade from the organization. Each test makes its own
 * organizations, devices and enrollments, so a database shared with other tests is not disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class DeviceCommandRepositoryIT extends ObaIntegrationTest {

    private static final String COMMAND_UUID_UNIQUE = "device_commands_command_uuid_uk";
    private static final String ENROLLMENT_FOREIGN_KEY = "device_commands_enrollment_id_device_id_organization_id_fk";
    private static final List<DeviceCommandStatus> OPEN_STATUSES =
            List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT, DeviceCommandStatus.NOT_NOW);
    private static final Instant CHECKED_IN_AT = Instant.parse("2026-12-20T09:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private DeviceCommandRepository deviceCommandRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private Organization organization;
    private Organization otherOrganization;
    private Device device;
    private DeviceEnrollment enrollment;

    /**
     * Purpose:
     * Makes two organizations of their own and a managed Mac of the first with an ACTIVE enrollment.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
        device = saveDevice(organization);
        enrollment = saveActiveEnrollment(organization, device);
    }

    /**
     * Purpose:
     * A new saved device of the organization with a serial no other test uses.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization that manages the Mac
     * @return the saved device
     */
    private Device saveDevice(Organization owningOrganization) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
    }

    /**
     * Purpose:
     * A new saved ACTIVE enrollment of the device, with a fingerprint no other test uses.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization the enrollment is written for
     * @param enrolledDevice     the device the enrollment names
     * @return the saved enrollment
     */
    private DeviceEnrollment saveActiveEnrollment(Organization owningOrganization, Device enrolledDevice) {
        return deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(owningOrganization.getId())
                .deviceId(enrolledDevice.getId())
                .status(DeviceEnrollmentStatus.ACTIVE)
                .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .identityCertificateNotAfter(Instant.parse("2027-12-20T00:00:00Z"))
                .attestedSerialNumber(enrolledDevice.getSerialNumber())
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .enrolledAt(Instant.parse("2026-12-20T08:00:00Z"))
                .build());
    }

    /**
     * Purpose:
     * A new QUEUED command for the enrollment, as the queue writes it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization the command is written for
     * @param commandDevice      the device the command names
     * @param commandEnrollment  the enrollment the command names
     * @return the unsaved command
     */
    private static DeviceCommand aCommand(Organization owningOrganization, Device commandDevice,
            DeviceEnrollment commandEnrollment) {
        return DeviceCommand.builder()
                .organizationId(owningOrganization.getId())
                .deviceId(commandDevice.getId())
                .enrollmentId(commandEnrollment.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(DeviceCommandRequestType.SECURITY_INFO)
                .payloadPlistEncrypted("encrypted-payload")
                .build();
    }

    /**
     * Purpose:
     * Saves a command and sets the time it was queued, so a test controls the order of the history.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param command  the command to save
     * @param queuedAt when the command was queued
     * @return the saved command
     */
    private DeviceCommand saveQueuedAt(DeviceCommand command, Instant queuedAt) {
        DeviceCommand saved = deviceCommandRepository.saveAndFlush(command);
        jdbcTemplate.update("UPDATE shrine.device_commands SET created_at = ? WHERE id = ?",
                Timestamp.from(queuedAt), saved.getId());
        return saved;
    }

    /**
     * Purpose:
     * The message of the database error that refused a write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param refusal the exception the write raised
     * @return the message of its root cause, which names the constraint
     */
    private static String refusalReason(DataIntegrityViolationException refusal) {
        return refusal.getMostSpecificCause().getMessage();
    }

    /**
     * Purpose:
     * Saving a command, where the database rules on CommandUUID and enrollment hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Saving a command")
    class SaveAndFlush {

        /**
         * Purpose:
         * A Mac's answer names only the CommandUUID, so it is unique across all organizations.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The same CommandUUID in two organizations is refused")
        void sameCommandUuidInTwoOrganizations_isRefused() {
            // Arrange
            // The organization's Mac has a command; another organization manages a Mac too.
            DeviceCommand saved = deviceCommandRepository.saveAndFlush(aCommand(organization, device, enrollment));
            Device otherDevice = saveDevice(otherOrganization);
            DeviceCommand other = aCommand(otherOrganization, otherDevice,
                    saveActiveEnrollment(otherOrganization, otherDevice));
            other.setCommandUuid(saved.getCommandUuid());

            // Act: the other organization saves a command with the same CommandUUID.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceCommandRepository.saveAndFlush(other));

            // Assert: the CommandUUID unique constraint refused it.
            assertTrue(refusalReason(refusal).contains(COMMAND_UUID_UNIQUE));
        }

        /**
         * Purpose:
         * A command can never name an enrollment of another device of the organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A command naming an enrollment of another device is refused")
        void enrollmentOfAnotherDevice_isRefused() {
            // Arrange: a command of this Mac names the enrollment of another Mac of the organization.
            Device otherDevice = saveDevice(organization);
            DeviceCommand command = aCommand(organization, device, saveActiveEnrollment(organization, otherDevice));

            // Act: the command is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceCommandRepository.saveAndFlush(command));

            // Assert: the composite enrollment foreign key refused it.
            assertTrue(refusalReason(refusal).contains(ENROLLMENT_FOREIGN_KEY));
        }

        /**
         * Purpose:
         * A command can never name an enrollment of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A command naming an enrollment of another organization is refused")
        void enrollmentOfAnotherOrganization_isRefused() {
            // Arrange: another organization writes a command naming this organization's device and enrollment.
            DeviceCommand command = aCommand(otherOrganization, device, enrollment);

            // Act: the command is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceCommandRepository.saveAndFlush(command));

            // Assert: the composite enrollment foreign key refused it.
            assertTrue(refusalReason(refusal).contains(ENROLLMENT_FOREIGN_KEY));
        }

        /**
         * Purpose:
         * The request type and status are stored as values of their native enums, a new command QUEUED.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A new command is stored QUEUED in the PostgreSQL enums")
        void newCommand_isStoredQueuedInTheNativeEnums() {
            // Arrange: a SecurityInfo for the Mac.
            DeviceCommand command = aCommand(organization, device, enrollment);

            // Act: the command is saved.
            DeviceCommand saved = deviceCommandRepository.saveAndFlush(command);

            // Assert: the columns hold SECURITY_INFO and QUEUED.
            assertEquals("SECURITY_INFO/" + DeviceCommandStatus.QUEUED.name(), jdbcTemplate.queryForObject(
                    "SELECT request_type::text || '/' || status::text FROM shrine.device_commands WHERE id = ?",
                    String.class, saved.getId()));
        }

        @Test
        @DisplayName("A ProfileList is stored as PROFILE_LIST in the PostgreSQL enum")
        void profileListCommand_isStoredInTheNativeEnum() {
            // Arrange: a ProfileList for the Mac, asked with its daily inventory.
            DeviceCommand command = aCommand(organization, device, enrollment);
            command.setRequestType(DeviceCommandRequestType.PROFILE_LIST);

            // Act: the command is saved.
            DeviceCommand saved = deviceCommandRepository.saveAndFlush(command);

            // Assert: the column holds PROFILE_LIST.
            assertEquals("PROFILE_LIST", jdbcTemplate.queryForObject(
                    "SELECT request_type::text FROM shrine.device_commands WHERE id = ?", String.class, saved.getId()));
        }
    }

    /**
     * Purpose:
     * Reading the command history of a device of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Reading the command history of a device")
    class FindByDeviceIdAndOrganizationIdOrderByCreatedAtDescIdDesc {

        /**
         * Purpose:
         * The history lists every command of the device, newest first, across its enrollments.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The commands of the device come back newest first")
        void commandsOfTheDevice_comeBackNewestFirst() {
            // Arrange
            // The Mac had a command yesterday and one today.
            DeviceCommand older = saveQueuedAt(aCommand(organization, device, enrollment),
                    Instant.parse("2026-12-19T08:00:00Z"));
            DeviceCommand newer = saveQueuedAt(aCommand(organization, device, enrollment),
                    Instant.parse("2026-12-20T08:00:00Z"));
            // Another Mac of the organization has a command too.
            Device otherDevice = saveDevice(organization);
            deviceCommandRepository.saveAndFlush(aCommand(organization, otherDevice,
                    saveActiveEnrollment(organization, otherDevice)));

            // Act: the history of the Mac is read.
            List<DeviceCommand> commandHistory = deviceCommandRepository
                    .findByDeviceIdAndOrganizationIdOrderByCreatedAtDescIdDesc(device.getId(), organization.getId());

            // Assert: only its two commands, today's first.
            assertEquals(2, commandHistory.size());
            assertEquals(List.of(newer.getId(), older.getId()), List.of(commandHistory.get(0).getId(),
                    commandHistory.get(1).getId()));
        }

        /**
         * Purpose:
         * Another organization reads no command of this organization's device.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The history is empty for another organization")
        void historyForAnotherOrganization_isEmpty() {
            // Arrange: the organization's Mac has a command.
            deviceCommandRepository.saveAndFlush(aCommand(organization, device, enrollment));

            // Act: another organization reads the history of the device.
            List<DeviceCommand> commandHistory = deviceCommandRepository
                    .findByDeviceIdAndOrganizationIdOrderByCreatedAtDescIdDesc(device.getId(),
                            otherOrganization.getId());

            // Assert: nothing comes back.
            assertTrue(commandHistory.isEmpty());
        }
    }

    /**
     * Purpose:
     * Deleting an organization, the only path that removes command rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Deleting the organization")
    class OrganizationDeleted {

        /**
         * Purpose:
         * The delete rules never block the deletion of an organization, and its commands go with it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Deleting the organization deletes its commands")
        void organizationDeleted_deletesCommands() {
            // Arrange: the Mac has a command.
            deviceCommandRepository.saveAndFlush(aCommand(organization, device, enrollment));

            // Act: the organization is deleted.
            jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organization.getId());

            // Assert: no command of it is left.
            assertEquals(0L, count("SELECT count(*) FROM shrine.device_commands WHERE organization_id = ?",
                    organization.getId()));
        }
    }

    /**
     * Purpose:
     * Whether an enrollment has an inventory command still waiting.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("existsByEnrollmentIdAndRequestTypeAndStatusIn")
    class ExistsByEnrollmentIdAndRequestTypeAndStatusIn {

        /**
         * Purpose:
         * Only a command of the type in one of the statuses counts.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Only a command of the type in one of the given statuses counts as waiting")
        void commandOfTypeInStatus_counts() {
            // Arrange: a QUEUED SecurityInfo and an acknowledged DeviceInformation.
            deviceCommandRepository.saveAndFlush(aCommand(organization, device, enrollment));
            DeviceCommand answered = aCommand(organization, device, enrollment);
            answered.setRequestType(DeviceCommandRequestType.DEVICE_INFORMATION);
            answered.setStatus(DeviceCommandStatus.ACKNOWLEDGED);
            deviceCommandRepository.saveAndFlush(answered);
            List<DeviceCommandStatus> open = List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT,
                    DeviceCommandStatus.NOT_NOW);

            // Act
            boolean securityInfoWaiting = deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndStatusIn(
                    enrollment.getId(), DeviceCommandRequestType.SECURITY_INFO, open);
            boolean deviceInformationWaiting = deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndStatusIn(
                    enrollment.getId(), DeviceCommandRequestType.DEVICE_INFORMATION, open);

            // Assert
            assertTrue(securityInfoWaiting);
            assertFalse(deviceInformationWaiting);
        }
    }

    /**
     * Purpose:
     * Which ACTIVE enrollments are due for their inventory.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("DeviceEnrollmentRepository.findDueForInventory")
    class FindDueForInventory {

        private static final List<DeviceCommandStatus> OPEN = List.of(DeviceCommandStatus.QUEUED,
                DeviceCommandStatus.SENT, DeviceCommandStatus.NOT_NOW);

        /**
         * Purpose:
         * The enrollments the query finds due, with a cut-off and a limit large enough for a shared database.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param askedBefore the cut-off
         * @return the ids of the due enrollments
         */
        private List<UUID> findDueIds(Instant askedBefore) {
            List<DeviceEnrollment> due = deviceEnrollmentRepository.findDueForInventory(DeviceEnrollmentStatus.ACTIVE,
                    DeviceCommandRequestType.DEVICE_INFORMATION, askedBefore, OPEN, Limit.of(100_000));
            List<UUID> dueIds = new ArrayList<>();
            for (DeviceEnrollment dueEnrollment : due) {
                dueIds.add(dueEnrollment.getId());
            }
            return dueIds;
        }

        /**
         * Purpose:
         * A new ACTIVE enrollment is due at once.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An ACTIVE enrollment never asked is due, an INACTIVE one never")
        void neverAsked_isDue() {
            // Arrange: a second Mac whose enrollment ended.
            Device retiredDevice = saveDevice(organization);
            DeviceEnrollment ended = saveActiveEnrollment(organization, retiredDevice);
            ended.setStatus(DeviceEnrollmentStatus.INACTIVE);
            ended.setDeactivatedAt(Instant.now());
            ended.setDeactivationReason(DeviceDeactivationReason.REPLACED);
            deviceEnrollmentRepository.saveAndFlush(ended);

            // Act
            List<UUID> dueIds = findDueIds(Instant.now().minusSeconds(86_400));

            // Assert
            assertTrue(dueIds.contains(enrollment.getId()));
            assertFalse(dueIds.contains(ended.getId()));
        }

        /**
         * Purpose:
         * A Mac asked after the cut-off, or with a command still waiting, is not due.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A Mac asked since the cut-off, or whose old command still waits, is not due")
        void recentOrWaiting_isNotDue() {
            // Arrange: an answered command queued an hour ago, and a second Mac whose old command still waits.
            DeviceCommand recent = aCommand(organization, device, enrollment);
            recent.setRequestType(DeviceCommandRequestType.DEVICE_INFORMATION);
            recent.setStatus(DeviceCommandStatus.ACKNOWLEDGED);
            saveQueuedAt(recent, Instant.now().minusSeconds(3_600));
            Device offlineDevice = saveDevice(organization);
            DeviceEnrollment offline = saveActiveEnrollment(organization, offlineDevice);
            DeviceCommand waiting = aCommand(organization, offlineDevice, offline);
            waiting.setRequestType(DeviceCommandRequestType.DEVICE_INFORMATION);
            saveQueuedAt(waiting, Instant.now().minusSeconds(5 * 86_400));

            // Act
            List<UUID> dueIds = findDueIds(Instant.now().minusSeconds(86_400));

            // Assert
            assertFalse(dueIds.contains(enrollment.getId()));
            assertFalse(dueIds.contains(offline.getId()));
        }

        /**
         * Purpose:
         * A Mac whose last answered command is older than the cut-off is due again.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A Mac whose last answered DeviceInformation is older than the cut-off is due again")
        void answeredBeforeCutOff_isDueAgain() {
            // Arrange: DeviceInformation answered two days ago, SecurityInfo queued now.
            DeviceCommand old = aCommand(organization, device, enrollment);
            old.setRequestType(DeviceCommandRequestType.DEVICE_INFORMATION);
            old.setStatus(DeviceCommandStatus.ACKNOWLEDGED);
            saveQueuedAt(old, Instant.now().minusSeconds(2 * 86_400));
            deviceCommandRepository.saveAndFlush(aCommand(organization, device, enrollment));

            // Act
            List<UUID> dueIds = findDueIds(Instant.now().minusSeconds(86_400));

            // Assert
            assertTrue(dueIds.contains(enrollment.getId()));
        }
    }

    /**
     * Purpose:
     * A new saved enrollment of the device in the given open status, beside the ACTIVE one of the setup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     * @param status             PENDING or AUTHENTICATED
     * @param renewsEnrollmentId the enrollment it renews, or null
     * @return the saved enrollment
     */
    private DeviceEnrollment saveOpenEnrollment(DeviceEnrollmentStatus status, UUID renewsEnrollmentId) {
        return deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .status(status)
                .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .identityCertificateNotAfter(Instant.parse("2027-12-20T00:00:00Z"))
                .attestedSerialNumber(device.getSerialNumber())
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .renewsEnrollmentId(renewsEnrollmentId)
                .build());
    }

    /**
     * Purpose:
     * A new saved command of the enrollment in the given type and status.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     * @param commandEnrollment the enrollment the command names
     * @param requestType       the command type
     * @param status            the command status
     * @param sentAt            when it was sent, or null when never sent
     * @return the saved command
     */
    private DeviceCommand saveCommand(DeviceEnrollment commandEnrollment, DeviceCommandRequestType requestType,
            DeviceCommandStatus status, Instant sentAt) {
        DeviceCommand command = aCommand(organization, device, commandEnrollment);
        command.setRequestType(requestType);
        command.setStatus(status);
        command.setSentAt(sentAt);
        return deviceCommandRepository.saveAndFlush(command);
    }

    private DeviceCommand reload(DeviceCommand command) {
        return deviceCommandRepository.findById(command.getId()).orElseThrow();
    }

    /**
     * Purpose:
     * Canceling the open commands of an enrollment that ends at a check-out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Canceling the open commands of an enrollment")
    class CancelOpenCommands {

        @Test
        @DisplayName("Cancels the open commands of the enrollment only, leaving answered ones and other enrollments")
        void openCommandsOfEnrollment_cancelsOnlyThose() {
            // Arrange
            // The enrollment has a queued, a deferred and an answered command; another enrollment has a queued one.
            DeviceEnrollment otherEnrollment = saveOpenEnrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            DeviceCommand queued = saveCommand(enrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.QUEUED, null);
            DeviceCommand notNow = saveCommand(enrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.NOT_NOW, CHECKED_IN_AT);
            DeviceCommand acknowledged = saveCommand(enrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.ACKNOWLEDGED, CHECKED_IN_AT);
            DeviceCommand foreign = saveCommand(otherEnrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.QUEUED, null);

            // Act: the open commands of the enrollment are canceled.
            Integer canceled = transactionTemplate.execute(status -> deviceCommandRepository.cancelOpenCommands(
                    enrollment.getId(), OPEN_STATUSES, DeviceCommandStatus.CANCELED, CHECKED_IN_AT));

            // Assert: only the two open commands of the enrollment are canceled, with the time they ended.
            assertEquals(2, canceled);
            assertEquals(DeviceCommandStatus.CANCELED, reload(queued).getStatus());
            assertEquals(CHECKED_IN_AT, reload(queued).getCompletedAt());
            assertEquals(DeviceCommandStatus.CANCELED, reload(notNow).getStatus());
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, reload(acknowledged).getStatus());
            assertEquals(DeviceCommandStatus.QUEUED, reload(foreign).getStatus());
        }
    }

    private DeviceCommand saveProfileCommand(DeviceCommandRequestType requestType, String profileIdentifier,
            DeviceCommandStatus status) {
        DeviceCommand command = aCommand(organization, device, enrollment);
        command.setRequestType(requestType);
        command.setProfileIdentifier(profileIdentifier);
        command.setStatus(status);
        return deviceCommandRepository.saveAndFlush(command);
    }

    @Nested
    @DisplayName("Cancelling the waiting commands a newer baseline command supersedes")
    class CancelWaitingBaselineCommands {

        private static final String PASSCODE = "com.korur.ulak.baseline.passcode";
        private static final List<DeviceCommandStatus> WAITING = List.of(DeviceCommandStatus.QUEUED,
                DeviceCommandStatus.NOT_NOW);

        @Test
        @DisplayName("Cancels a waiting install of the same profile only, never a sent one or another profile's")
        void waitingInstallOfTheProfile_isTheOnlyOneCancelled() {
            // Arrange: two waiting installs of the profile, a sent one, and a waiting install of another profile.
            DeviceCommand queued = saveProfileCommand(DeviceCommandRequestType.INSTALL_PROFILE, PASSCODE,
                    DeviceCommandStatus.QUEUED);
            DeviceCommand notNow = saveProfileCommand(DeviceCommandRequestType.INSTALL_PROFILE, PASSCODE,
                    DeviceCommandStatus.NOT_NOW);
            DeviceCommand sent = saveProfileCommand(DeviceCommandRequestType.INSTALL_PROFILE, PASSCODE,
                    DeviceCommandStatus.SENT);
            DeviceCommand otherProfile = saveProfileCommand(DeviceCommandRequestType.INSTALL_PROFILE,
                    "com.korur.ulak.company-portal", DeviceCommandStatus.QUEUED);

            // Act
            Integer canceled = transactionTemplate.execute(status -> deviceCommandRepository
                    .cancelWaitingProfileCommands(enrollment.getId(), DeviceCommandRequestType.INSTALL_PROFILE,
                            PASSCODE, WAITING, DeviceCommandStatus.CANCELED, CHECKED_IN_AT));

            // Assert
            assertEquals(2, canceled);
            assertEquals(DeviceCommandStatus.CANCELED, reload(queued).getStatus());
            assertEquals(CHECKED_IN_AT, reload(queued).getCompletedAt());
            assertEquals(DeviceCommandStatus.CANCELED, reload(notNow).getStatus());
            assertEquals(DeviceCommandStatus.SENT, reload(sent).getStatus());
            assertEquals(DeviceCommandStatus.QUEUED, reload(otherProfile).getStatus());
        }

        @Test
        @DisplayName("Cancels a waiting DeclarativeManagement, never a sent one or a command of another kind")
        void waitingDeclarativeManagement_isTheOnlyOneCancelled() {
            // Arrange: a waiting and a sent DeclarativeManagement, and a waiting command of another kind.
            DeviceCommand queued = saveProfileCommand(DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, null,
                    DeviceCommandStatus.QUEUED);
            DeviceCommand sent = saveProfileCommand(DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, null,
                    DeviceCommandStatus.SENT);
            DeviceCommand otherKind = saveProfileCommand(DeviceCommandRequestType.SECURITY_INFO, null,
                    DeviceCommandStatus.QUEUED);

            // Act
            Integer canceled = transactionTemplate.execute(status -> deviceCommandRepository.cancelWaitingCommands(
                    enrollment.getId(), DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, WAITING,
                    DeviceCommandStatus.CANCELED, CHECKED_IN_AT));

            // Assert
            assertEquals(1, canceled);
            assertEquals(DeviceCommandStatus.CANCELED, reload(queued).getStatus());
            assertEquals(DeviceCommandStatus.SENT, reload(sent).getStatus());
            assertEquals(DeviceCommandStatus.QUEUED, reload(otherKind).getStatus());
        }
    }

    /**
     * Purpose:
     * Moving the open commands of chosen types to the enrollment that replaces the current one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Moving open commands of chosen types to a new enrollment")
    class MoveOpenCommands {

        @Test
        @DisplayName("Moves only the open commands of the given types to the new enrollment")
        void openCommandsOfTypes_moveToNewEnrollment() {
            // Arrange
            // The enrollment has an open lock, an open inventory command and an answered erase.
            DeviceEnrollment newEnrollment = saveOpenEnrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            DeviceCommand lock = saveCommand(enrollment, DeviceCommandRequestType.DEVICE_LOCK,
                    DeviceCommandStatus.SENT, CHECKED_IN_AT);
            DeviceCommand info = saveCommand(enrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.QUEUED, null);
            DeviceCommand answeredErase = saveCommand(enrollment, DeviceCommandRequestType.ERASE_DEVICE,
                    DeviceCommandStatus.ERROR, CHECKED_IN_AT);

            // Act: open lock and erase commands are moved to the new enrollment.
            Integer moved = transactionTemplate.execute(status -> deviceCommandRepository.moveOpenCommands(
                    enrollment.getId(), newEnrollment.getId(), OPEN_STATUSES,
                    List.of(DeviceCommandRequestType.DEVICE_LOCK, DeviceCommandRequestType.ERASE_DEVICE),
                    CHECKED_IN_AT));

            // Assert: only the open lock moved.
            assertEquals(1, moved);
            assertEquals(newEnrollment.getId(), reload(lock).getEnrollmentId());
            assertEquals(enrollment.getId(), reload(info).getEnrollmentId());
            assertEquals(enrollment.getId(), reload(answeredErase).getEnrollmentId());
        }
    }

    /**
     * Purpose:
     * Moving the commands of a renewed enrollment to its renewal, expired sent ones included.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Moving the commands of a renewed enrollment")
    class MoveRenewedCommands {

        @Test
        @DisplayName("Moves open commands and expired commands that were sent, never answered or unsent expired ones")
        void openAndSentExpiredCommands_moveToRenewal() {
            // Arrange
            // A pending renewal of the enrollment, and commands in every relevant state.
            DeviceEnrollment renewal = saveOpenEnrollment(DeviceEnrollmentStatus.PENDING, enrollment.getId());
            DeviceCommand queued = saveCommand(enrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.QUEUED, null);
            DeviceCommand sentExpired = saveCommand(enrollment, DeviceCommandRequestType.REMOVE_PROFILE,
                    DeviceCommandStatus.EXPIRED, CHECKED_IN_AT);
            DeviceCommand unsentExpired = saveCommand(enrollment, DeviceCommandRequestType.REMOVE_PROFILE,
                    DeviceCommandStatus.EXPIRED, null);
            DeviceCommand acknowledged = saveCommand(enrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.ACKNOWLEDGED, CHECKED_IN_AT);

            // Act: the commands of the renewed enrollment are moved to the renewal.
            Integer moved = transactionTemplate.execute(status -> deviceCommandRepository.moveRenewedCommands(
                    enrollment.getId(), renewal.getId(), OPEN_STATUSES, DeviceCommandStatus.EXPIRED, CHECKED_IN_AT));

            // Assert: the open and the sent expired command moved, the others stayed.
            assertEquals(2, moved);
            assertEquals(renewal.getId(), reload(queued).getEnrollmentId());
            assertEquals(renewal.getId(), reload(sentExpired).getEnrollmentId());
            assertEquals(enrollment.getId(), reload(unsentExpired).getEnrollmentId());
            assertEquals(enrollment.getId(), reload(acknowledged).getEnrollmentId());
        }
    }

    /**
     * Purpose:
     * Finding the command a Mac's status report names, only among its own enrollment's commands.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("findByCommandUuidAndEnrollmentIdAndOrganizationId")
    class FindReportedCommand {

        @Test
        @DisplayName("The command of the enrollment is found by its CommandUUID")
        void ownCommand_isFound() {
            // Arrange: the Mac has a command.
            DeviceCommand command = deviceCommandRepository.saveAndFlush(aCommand(organization, device, enrollment));

            // Act: the Mac reports on it.
            Optional<DeviceCommand> found = deviceCommandRepository.findByCommandUuidAndEnrollmentIdAndOrganizationId(
                    command.getCommandUuid(), enrollment.getId(), organization.getId());

            // Assert: it is the same command.
            assertEquals(command.getId(), found.orElseThrow().getId());
        }

        @Test
        @DisplayName("A command of another enrollment or another organization is never found")
        void commandOfAnotherEnrollmentOrOrganization_isNotFound() {
            // Arrange: another Mac of the organization has a command.
            Device otherDevice = saveDevice(organization);
            DeviceEnrollment otherEnrollment = saveActiveEnrollment(organization, otherDevice);
            DeviceCommand foreign = deviceCommandRepository.saveAndFlush(
                    aCommand(organization, otherDevice, otherEnrollment));

            // Act: this Mac reports on it, and on it under another organization.
            Optional<DeviceCommand> byOtherEnrollment =
                    deviceCommandRepository.findByCommandUuidAndEnrollmentIdAndOrganizationId(
                            foreign.getCommandUuid(), enrollment.getId(), organization.getId());
            Optional<DeviceCommand> byOtherOrganization =
                    deviceCommandRepository.findByCommandUuidAndEnrollmentIdAndOrganizationId(
                            foreign.getCommandUuid(), otherEnrollment.getId(), otherOrganization.getId());

            // Assert: neither finds it.
            assertFalse(byOtherEnrollment.isPresent());
            assertFalse(byOtherOrganization.isPresent());
        }
    }

    /**
     * Purpose:
     * Choosing the next command of an enrollment: the oldest one in the given statuses.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc")
    class FindNextCommand {

        @Test
        @DisplayName("The oldest command in the given statuses comes first; answered ones and other statuses never")
        void oldestInStatuses_isChosen() {
            // Arrange: an answered command first, then a NOT_NOW one, then a QUEUED one.
            DeviceCommand answered = aCommand(organization, device, enrollment);
            answered.setStatus(DeviceCommandStatus.ACKNOWLEDGED);
            saveQueuedAt(answered, Instant.parse("2026-12-20T09:00:00Z"));
            DeviceCommand declined = aCommand(organization, device, enrollment);
            declined.setStatus(DeviceCommandStatus.NOT_NOW);
            DeviceCommand savedDeclined = saveQueuedAt(declined, Instant.parse("2026-12-20T10:00:00Z"));
            DeviceCommand queued = saveQueuedAt(aCommand(organization, device, enrollment),
                    Instant.parse("2026-12-20T11:00:00Z"));

            // Act: the next command with and without the declined ones.
            Optional<DeviceCommand> withDeclined = deviceCommandRepository
                    .findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(enrollment.getId(),
                            organization.getId(), List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT,
                                    DeviceCommandStatus.NOT_NOW));
            Optional<DeviceCommand> withoutDeclined = deviceCommandRepository
                    .findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(enrollment.getId(),
                            organization.getId(), List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT));

            // Assert: the oldest open one in each set.
            assertEquals(savedDeclined.getId(), withDeclined.orElseThrow().getId());
            assertEquals(queued.getId(), withoutDeclined.orElseThrow().getId());
        }

        @Test
        @DisplayName("Another organization never gets the enrollment's commands")
        void otherOrganization_getsNothing() {
            // Arrange: the Mac has a QUEUED command.
            deviceCommandRepository.saveAndFlush(aCommand(organization, device, enrollment));

            // Act: the next command is asked for under another organization.
            Optional<DeviceCommand> next = deviceCommandRepository
                    .findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(enrollment.getId(),
                            otherOrganization.getId(), List.of(DeviceCommandStatus.QUEUED));

            // Assert: there is none.
            assertFalse(next.isPresent());
        }
    }

    @Nested
    @DisplayName("lockDestructiveActions and countByOrganizationIdAndRequestTypeInAndCreatedAtGreaterThanEqual")
    class DestructiveActionBudget {

        @Test
        @DisplayName("The lock is taken before any command exists")
        void noCommands_lockIsTaken() {
            // Act and Assert: the advisory lock answers once, inside the test's transaction.
            Long taken = transactionTemplate.execute(status ->
                    deviceCommandRepository.lockDestructiveActions("ulak-destructive:" + organization.getId()));
            assertEquals(1L, taken);
        }

        @Test
        @DisplayName("Only the organization's locks and erases of the window count")
        void budgetCount_countsOnlyRecentLocksAndErasesOfTheOrganization() {
            // Arrange: a recent lock and erase, an old lock, a recent inventory command, and another
            // organization's recent erase.
            Instant now = Instant.parse("2026-12-21T12:00:00Z");
            DeviceCommand lock = aCommand(organization, device, enrollment);
            lock.setRequestType(DeviceCommandRequestType.DEVICE_LOCK);
            saveQueuedAt(lock, now.minusSeconds(600));
            DeviceCommand erase = aCommand(organization, device, enrollment);
            erase.setRequestType(DeviceCommandRequestType.ERASE_DEVICE);
            saveQueuedAt(erase, now.minusSeconds(3600));
            DeviceCommand oldLock = aCommand(organization, device, enrollment);
            oldLock.setRequestType(DeviceCommandRequestType.DEVICE_LOCK);
            saveQueuedAt(oldLock, now.minusSeconds(3601));
            saveQueuedAt(aCommand(organization, device, enrollment), now.minusSeconds(60));
            Device otherDevice = saveDevice(otherOrganization);
            DeviceCommand otherErase = aCommand(otherOrganization, otherDevice,
                    saveActiveEnrollment(otherOrganization, otherDevice));
            otherErase.setRequestType(DeviceCommandRequestType.ERASE_DEVICE);
            saveQueuedAt(otherErase, now.minusSeconds(60));

            // Act
            long actions = deviceCommandRepository.countByOrganizationIdAndRequestTypeInAndCreatedAtGreaterThanEqual(
                    organization.getId(), List.of(DeviceCommandRequestType.DEVICE_LOCK,
                            DeviceCommandRequestType.ERASE_DEVICE), now.minusSeconds(3600));

            // Assert: the lock and the erase at the window's start.
            assertEquals(2L, actions);
        }
    }

    @Nested
    @DisplayName("Counting and finding retirements")
    class Retirements {

        /**
         * Builds a RemoveProfile of the enrollment, with a deadline when it is a retirement.
         */
        private DeviceCommand aRemoval(Organization owningOrganization, Device commandDevice,
                DeviceEnrollment commandEnrollment, boolean retirement) {
            DeviceCommand removal = aCommand(owningOrganization, commandDevice, commandEnrollment);
            removal.setRequestType(DeviceCommandRequestType.REMOVE_PROFILE);
            if (retirement) {
                removal.setDeadlineAt(Instant.parse("2026-12-29T12:00:00Z"));
            }
            return removal;
        }

        @Test
        @DisplayName("Only the organization's removals with a deadline in the window count as retirements")
        void retirementCount_countsOnlyRecentRetirementsOfTheOrganization() {
            // Arrange: a recent retirement, an old one, a recent baseline removal without a deadline, and
            // another organization's recent retirement.
            Instant now = Instant.parse("2026-12-22T12:00:00Z");
            saveQueuedAt(aRemoval(organization, device, enrollment, true), now.minusSeconds(3600));
            saveQueuedAt(aRemoval(organization, device, enrollment, true), now.minusSeconds(3601));
            saveQueuedAt(aRemoval(organization, device, enrollment, false), now.minusSeconds(60));
            Device otherDevice = saveDevice(otherOrganization);
            saveQueuedAt(aRemoval(otherOrganization, otherDevice, saveActiveEnrollment(otherOrganization,
                    otherDevice), true), now.minusSeconds(60));

            // Act
            long retirements = deviceCommandRepository
                    .countByOrganizationIdAndRequestTypeAndDeadlineAtIsNotNullAndCreatedAtGreaterThanEqual(
                            organization.getId(), DeviceCommandRequestType.REMOVE_PROFILE, now.minusSeconds(3600));

            // Assert: only the retirement at the window's start.
            assertEquals(1L, retirements);
        }

        @Test
        @DisplayName("A retirement in one of the given statuses is found; a baseline removal or a refused one is not")
        void retirementInStatus_isFound() {
            // Arrange: a baseline removal waiting, and a retirement the Mac refused.
            deviceCommandRepository.saveAndFlush(aRemoval(organization, device, enrollment, false));
            DeviceCommand refused = aRemoval(organization, device, enrollment, true);
            refused.setStatus(DeviceCommandStatus.ERROR);
            deviceCommandRepository.saveAndFlush(refused);
            List<DeviceCommandStatus> asked = List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.CANCELED);

            // Act: before and after a canceled retirement is added.
            boolean beforeRetirement = deviceCommandRepository
                    .existsByEnrollmentIdAndRequestTypeAndDeadlineAtIsNotNullAndStatusIn(enrollment.getId(),
                            DeviceCommandRequestType.REMOVE_PROFILE, asked);
            DeviceCommand canceled = aRemoval(organization, device, enrollment, true);
            canceled.setStatus(DeviceCommandStatus.CANCELED);
            deviceCommandRepository.saveAndFlush(canceled);
            boolean afterRetirement = deviceCommandRepository
                    .existsByEnrollmentIdAndRequestTypeAndDeadlineAtIsNotNullAndStatusIn(enrollment.getId(),
                            DeviceCommandRequestType.REMOVE_PROFILE, asked);

            // Assert: only the canceled retirement counts.
            assertFalse(beforeRetirement);
            assertTrue(afterRetirement);
        }
    }
}
