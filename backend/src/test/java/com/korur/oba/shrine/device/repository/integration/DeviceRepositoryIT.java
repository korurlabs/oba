package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the device table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * What these tests protect lives in the database, not in Java: the partial unique serial index, the
 * foreign key and delete rule of the owner, the native status enum and the soft-delete restriction on
 * the organization-scoped lookups. A mock cannot show any of them. Each test makes its own
 * organizations, users and serial numbers, so a database shared with other tests is not disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
class DeviceRepositoryIT extends ObaIntegrationTest {

    private static final String OWNER_FOREIGN_KEY = "devices_owner_user_id_fk";
    private static final String SERIAL_UNIQUE_INDEX = "devices_organization_id_serial_number_uk";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Organization organization;
    private Organization otherOrganization;

    /**
     * Purpose:
     * Makes two organizations of their own for each test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
    }

    /**
     * Purpose:
     * A serial number no other test uses, in the shape of a Mac serial.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @return a fresh serial number
     */
    private static String aSerialNumber() {
        return "C02" + uniqueSuffix().toUpperCase();
    }

    /**
     * Purpose:
     * A new device of the organization with the serial, as the first enrollment makes it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param owningOrganization the organization that manages the Mac
     * @param serialNumber       the Mac's serial number
     * @return the unsaved device
     */
    private static Device aDevice(Organization owningOrganization, String serialNumber) {
        return Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber(serialNumber)
                .build();
    }

    /**
     * Purpose:
     * The name of the database constraint that refused a write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param refusal the exception the write raised
     * @return the message of its root cause, which names the constraint
     */
    private static String refusalReason(DataIntegrityViolationException refusal) {
        return refusal.getMostSpecificCause().getMessage();
    }

    /**
     * Purpose:
     * Saving a device, where the database rules on serials, owners and status hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Nested
    @DisplayName("Saving a device")
    class SaveAndFlush {

        /**
         * Purpose:
         * Two live devices of one organization may not share a serial number.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A second live device with the same serial in one organization is refused")
        void sameSerialInOneOrganization_isRefused() {
            // Arrange
            // The organization already manages a Mac with this serial.
            String serialNumber = aSerialNumber();
            deviceRepository.saveAndFlush(aDevice(organization, serialNumber));

            // Act: a second device with the same serial is saved in the same organization.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceRepository.saveAndFlush(aDevice(organization, serialNumber)));

            // Assert: the partial unique serial index refused it.
            assertTrue(refusalReason(refusal).contains(SERIAL_UNIQUE_INDEX));
        }

        /**
         * Purpose:
         * A serial number is unique per organization only, so two organizations may hold the same Mac
         * serial.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("The same serial in two organizations is allowed")
        void sameSerialInTwoOrganizations_isAllowed() {
            // Arrange
            // One organization already manages a Mac with this serial.
            String serialNumber = aSerialNumber();
            deviceRepository.saveAndFlush(aDevice(organization, serialNumber));

            // Act: another organization saves a device with the same serial.
            Device otherDevice = deviceRepository.saveAndFlush(aDevice(otherOrganization, serialNumber));

            // Assert: the other organization finds its own device.
            Optional<Device> found = deviceRepository.findByIdAndOrganizationId(otherDevice.getId(),
                    otherOrganization.getId());
            assertEquals(serialNumber, found.orElseThrow().getSerialNumber());
        }

        /**
         * Purpose:
         * A soft deleted device frees its serial, so a Mac that comes back enrolls again as a new
         * device.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A soft deleted device frees its serial for a new device")
        void serialOfSoftDeletedDevice_canBeUsedAgain() {
            // Arrange
            // The organization managed a Mac with this serial and deleted it.
            String serialNumber = aSerialNumber();
            Device removed = deviceRepository.saveAndFlush(aDevice(organization, serialNumber));
            deviceRepository.delete(removed);

            // Act: a new device with the same serial is saved.
            Device returned = deviceRepository.saveAndFlush(aDevice(organization, serialNumber));

            // Assert: both rows exist, and only the new one is live.
            assertEquals(2L, count("SELECT count(*) FROM shrine.devices WHERE organization_id = ? AND serial_number = ?",
                    organization.getId(), serialNumber));
            assertEquals(1L, count("SELECT count(*) FROM shrine.devices WHERE organization_id = ? AND serial_number = ? "
                    + "AND deleted = FALSE AND id = ?", organization.getId(), serialNumber, returned.getId()));
        }

        /**
         * Purpose:
         * The owner must be an existing user.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An owner that is not an existing user is refused")
        void ownerThatIsNoUser_isRefused() {
            // Arrange
            // A device names an owner id no user has.
            Device device = aDevice(organization, aSerialNumber());
            device.setOwnerUserId(UUID.randomUUID());

            // Act: the device is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceRepository.saveAndFlush(device));

            // Assert: the owner foreign key refused it.
            assertTrue(refusalReason(refusal).contains(OWNER_FOREIGN_KEY));
        }

        /**
         * Purpose:
         * Deleting the owner leaves the Mac managed and without an owner.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("Deleting the owner keeps the device and clears its owner")
        void ownerDeleted_keepsDeviceAndClearsOwner() {
            // Arrange
            // An admin assigned a user as the owner of the Mac.
            User owner = createUser();
            Device device = aDevice(organization, aSerialNumber());
            device.setOwnerUserId(owner.getId());
            Device saved = deviceRepository.saveAndFlush(device);

            // Act: the user is deleted.
            jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", owner.getId());

            // Assert: the device is still found, with no owner.
            Device found = deviceRepository.findByIdAndOrganizationId(saved.getId(), organization.getId()).orElseThrow();
            assertNull(found.getOwnerUserId());
        }

        /**
         * Purpose:
         * The status and the check-in time are stored as written, the status as a value of the native
         * enum.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("The status round-trips through the PostgreSQL enum")
        void enrolledStatus_isStoredInTheNativeEnum() {
            // Arrange
            // A new device starts PENDING; it then enrolls and checks in.
            Device saved = deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));
            Instant checkedInAt = Instant.parse("2026-12-19T09:30:00Z");
            saved.setStatus(DeviceStatus.ENROLLED);
            saved.setLastCheckInAt(checkedInAt);

            // Act: the device is saved and read back.
            deviceRepository.saveAndFlush(saved);
            Device found = deviceRepository.findByIdAndOrganizationId(saved.getId(), organization.getId()).orElseThrow();

            // Assert: the entity and the column both hold ENROLLED, and the check-in time is kept.
            assertEquals(DeviceStatus.ENROLLED, found.getStatus());
            assertEquals(checkedInAt, found.getLastCheckInAt());
            assertEquals("ENROLLED", jdbcTemplate.queryForObject(
                    "SELECT status::text FROM shrine.devices WHERE id = ?", String.class, saved.getId()));
        }

        /**
         * Purpose:
         * A device saved without a status starts PENDING.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A new device starts PENDING")
        void newDevice_startsPending() {
            // Arrange
            // A device is built with only its organization and serial.
            Device device = aDevice(organization, aSerialNumber());

            // Act: the device is saved.
            Device saved = deviceRepository.saveAndFlush(device);

            // Assert: the column holds PENDING.
            assertEquals("PENDING", jdbcTemplate.queryForObject(
                    "SELECT status::text FROM shrine.devices WHERE id = ?", String.class, saved.getId()));
        }
    }

    /**
     * Purpose:
     * Finding a device of the organization by its ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Nested
    @DisplayName("Finding a device of the organization")
    class FindByIdAndOrganizationId {

        /**
         * Purpose:
         * A device of another organization reads as missing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A device of another organization is not found")
        void deviceOfOtherOrganization_isNotFound() {
            // Arrange
            // The organization manages a Mac.
            Device device = deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));

            // Act: another organization looks it up by its ID.
            Optional<Device> found = deviceRepository.findByIdAndOrganizationId(device.getId(), otherOrganization.getId());

            // Assert: nothing is found.
            assertTrue(found.isEmpty());
        }

        /**
         * Purpose:
         * A soft deleted device reads as missing for its own organization too.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A soft deleted device is not found")
        void softDeletedDevice_isNotFound() {
            // Arrange
            // The organization managed a Mac and deleted it.
            Device device = deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));
            deviceRepository.delete(device);

            // Act: the organization looks it up by its ID.
            Optional<Device> found = deviceRepository.findByIdAndOrganizationId(device.getId(), organization.getId());

            // Assert: nothing is found, though the row is kept.
            assertTrue(found.isEmpty());
            assertEquals(1L, count("SELECT count(*) FROM shrine.devices WHERE id = ? AND deleted = TRUE",
                    device.getId()));
        }
    }

    /**
     * Purpose:
     * Finding and locking a device of the organization by its ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Nested
    @DisplayName("Locking a device of the organization")
    class FindByIdAndOrganizationIdForUpdate {

        /**
         * Purpose:
         * The lock finds the organization's own device and never one of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("The lock finds the organization's own device and not one of another organization")
        void deviceOfOtherOrganization_isNotLocked() {
            // Arrange
            // The organization manages a Mac; the lock needs a transaction.
            Device device = deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act: the organization and another organization each lock it by its ID.
            Optional<Device> own = transaction.execute((TransactionStatus status) ->
                    deviceRepository.findByIdAndOrganizationIdForUpdate(device.getId(), organization.getId()));
            Optional<Device> other = transaction.execute((TransactionStatus status) ->
                    deviceRepository.findByIdAndOrganizationIdForUpdate(device.getId(), otherOrganization.getId()));

            // Assert: only the owning organization gets the device.
            assertEquals(device.getId(), own.orElseThrow().getId());
            assertTrue(other.isEmpty());
        }

        /**
         * Purpose:
         * A soft deleted device is never locked.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("A soft deleted device is not locked")
        void softDeletedDevice_isNotLocked() {
            // Arrange
            // The organization managed a Mac and deleted it; the lock needs a transaction.
            Device device = deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));
            deviceRepository.delete(device);
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act: the organization locks it by its ID.
            Optional<Device> locked = transaction.execute((TransactionStatus status) ->
                    deviceRepository.findByIdAndOrganizationIdForUpdate(device.getId(), organization.getId()));

            // Assert: nothing is found.
            assertTrue(locked.isEmpty());
        }
    }

    /**
     * Purpose:
     * Listing the organization's live Macs in one status.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Listing the organization's Macs in one status")
    class FindByOrganizationIdAndStatusOrderBySerialNumberAsc {

        @Test
        @DisplayName("Only the organization's live Macs in the status are listed, by serial number")
        void enrolledLiveMacsOfTheOrganization_areListedBySerial() {
            // Arrange
            // Two enrolled Macs saved out of serial order, a pending one, a deleted enrolled one and one of
            // another organization.
            Device second = aDevice(organization, "C02B" + uniqueSuffix().toUpperCase());
            second.setStatus(DeviceStatus.ENROLLED);
            Device first = aDevice(organization, "C02A" + uniqueSuffix().toUpperCase());
            first.setStatus(DeviceStatus.ENROLLED);
            deviceRepository.saveAndFlush(second);
            deviceRepository.saveAndFlush(first);
            deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));
            Device deleted = aDevice(organization, aSerialNumber());
            deleted.setStatus(DeviceStatus.ENROLLED);
            deviceRepository.delete(deviceRepository.saveAndFlush(deleted));
            Device foreign = aDevice(otherOrganization, aSerialNumber());
            foreign.setStatus(DeviceStatus.ENROLLED);
            deviceRepository.saveAndFlush(foreign);

            // Act: the organization's enrolled Macs are listed.
            List<Device> enrolled = deviceRepository.findByOrganizationIdAndStatusOrderBySerialNumberAsc(
                    organization.getId(), DeviceStatus.ENROLLED);

            // Assert: exactly the two live enrolled Macs, by serial number.
            assertEquals(List.of(first.getSerialNumber(), second.getSerialNumber()),
                    List.of(enrolled.get(0).getSerialNumber(), enrolled.get(1).getSerialNumber()));
            assertEquals(2, enrolled.size());
        }
    }

    /**
     * Purpose:
     * Finding the organization's live Macs by serial number, as Cloudflare's posture check does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Nested
    @DisplayName("Finding the organization's Macs by serial number")
    class FindByOrganizationIdAndSerialNumberIn {

        @Test
        @DisplayName("Only the organization's live Macs with the serial numbers are found")
        void serialsOfOtherOrganizationOrDeletedMac_areNotFound() {
            // Arrange
            // The organization's Mac, its deleted Mac and another organization's Mac, all asked for by serial.
            Device own = deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));
            Device deleted = deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));
            deviceRepository.delete(deleted);
            deviceRepository.flush();
            Device foreign = deviceRepository.saveAndFlush(aDevice(otherOrganization, aSerialNumber()));

            // Act: the organization's Macs among the three serial numbers are found.
            List<Device> found = deviceRepository.findByOrganizationIdAndSerialNumberIn(organization.getId(),
                    List.of(own.getSerialNumber(), deleted.getSerialNumber(), foreign.getSerialNumber()));

            // Assert: only the organization's live Mac.
            assertEquals(List.of(own.getId()), List.of(found.get(0).getId()));
            assertEquals(1, found.size());
        }

        @Test
        @DisplayName("No serial number finds nothing")
        void noSerialNumber_findsNothing() {
            // Arrange: the organization has a Mac.
            deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));

            // Act: nothing is asked for.
            List<Device> found = deviceRepository.findByOrganizationIdAndSerialNumberIn(organization.getId(),
                    List.of());

            // Assert: nothing is found.
            assertEquals(0, found.size());
        }
    }

    /**
     * Purpose:
     * Telling whether an organization ever had a device, deleted ones included.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Telling whether an organization ever had a device")
    class ExistsAnyDeviceIncludingDeleted {

        @Test
        @DisplayName("An organization whose only device is deleted still had one")
        void onlyDeletedDevice_counts() {
            // Arrange
            // The organization's only Mac was deleted.
            deviceRepository.delete(deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber())));
            deviceRepository.flush();

            // Act and Assert: the organization had a device.
            assertTrue(deviceRepository.existsAnyDeviceIncludingDeleted(organization.getId()));
        }

        @Test
        @DisplayName("An organization that never had a device has none")
        void noDevice_doesNotCount() {
            // Act and Assert: an organization without devices had none.
            assertFalse(deviceRepository.existsAnyDeviceIncludingDeleted(organization.getId()));
        }
    }

    /**
     * Purpose:
     * Listing every organization that ever had a device, deleted ones included.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Listing the organizations that ever had a device")
    class FindOrganizationIdsWithAnyDeviceIncludingDeleted {

        @Test
        @DisplayName("An organization with live or deleted devices is listed once; one without devices is not")
        void organizationsWithDevices_areListedOnce() {
            // Arrange
            // The organization has a live and a deleted Mac; the other organization has none.
            deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber()));
            deviceRepository.delete(deviceRepository.saveAndFlush(aDevice(organization, aSerialNumber())));
            deviceRepository.flush();

            // Act: the organizations with devices are listed.
            List<UUID> organizationIds =
                    deviceRepository.findOrganizationIdsWithAnyDeviceIncludingDeleted();

            // Assert: the organization is listed exactly once, the other not at all.
            assertEquals(1L, countOccurrences(organizationIds, organization.getId()));
            assertFalse(organizationIds.contains(otherOrganization.getId()));
        }

        /**
         * Purpose:
         * Counts how often an organization appears in a list.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param organizationIds the list
         * @param organizationId  the organization to count
         * @return how often it appears
         */
        private long countOccurrences(List<UUID> organizationIds, UUID organizationId) {
            long occurrences = 0;
            // Count every entry that is the organization.
            for (UUID listed : organizationIds) {
                if (listed.equals(organizationId)) {
                    occurrences++;
                }
            }
            return occurrences;
        }
    }
}
