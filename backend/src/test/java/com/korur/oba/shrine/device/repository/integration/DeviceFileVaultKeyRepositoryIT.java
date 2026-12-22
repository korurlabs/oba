package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the escrowed FileVault key table and its repository against the Flyway-migrated PostgreSQL
 * schema.
 *
 * Bigger picture:
 * What these tests protect lives in the database: one current key per device, the composite foreign
 * key that keeps a key on a device of its own organization, the superseded time never before the
 * escrow and the cascade from the organization. Each test makes its own organizations and devices, so
 * a database shared with other tests is not disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
class DeviceFileVaultKeyRepositoryIT extends ObaIntegrationTest {

    private static final String CURRENT_KEY_UNIQUE = "device_filevault_keys_device_id_current_uk";
    private static final String DEVICE_FOREIGN_KEY = "device_filevault_keys_device_id_organization_id_fk";
    private static final String SUPERSEDED_CHECK = "device_filevault_keys_superseded_at_ck";
    private static final Instant ESCROWED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;

    private Organization organization;
    private Organization otherOrganization;
    private Device device;

    /**
     * Purpose:
     * Makes two organizations of their own and a managed Mac of the first.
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
     * A new current key of the device, as escrow writes it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization the key is written for
     * @param keyDevice          the device the key names
     * @return the unsaved key
     */
    private static DeviceFileVaultKey aCurrentKey(Organization owningOrganization, Device keyDevice) {
        return DeviceFileVaultKey.builder()
                .organizationId(owningOrganization.getId())
                .deviceId(keyDevice.getId())
                .recoveryKeyCmsEncrypted("wrapped-recovery-key-cms")
                .escrowedAt(ESCROWED_AT)
                .build();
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
     * Saving a key, where the database rules on current keys, devices and times hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Saving a key")
    class SaveAndFlush {

        /**
         * Purpose:
         * A device has at most one current key.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A second current key for one device is refused")
        void secondCurrentKey_isRefused() {
            // Arrange: the Mac has a current key.
            deviceFileVaultKeyRepository.saveAndFlush(aCurrentKey(organization, device));
            DeviceFileVaultKey second = aCurrentKey(organization, device);

            // Act: another current key is saved for it.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceFileVaultKeyRepository.saveAndFlush(second));

            // Assert: the current-key unique index refused it.
            assertTrue(refusalReason(refusal).contains(CURRENT_KEY_UNIQUE));
        }

        /**
         * Purpose:
         * A rotation keeps the superseded key beside the new current one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A superseded key stays beside the new current key")
        void supersededKey_staysBesideTheNewCurrentKey() {
            // Arrange: the Mac's key was superseded.
            DeviceFileVaultKey previous = aCurrentKey(organization, device);
            previous.setSupersededAt(Instant.parse("2026-12-20T10:00:00Z"));
            deviceFileVaultKeyRepository.saveAndFlush(previous);

            // Act: the rotated key is saved as current.
            deviceFileVaultKeyRepository.saveAndFlush(aCurrentKey(organization, device));

            // Assert: both rows are kept.
            assertEquals(2L, count("SELECT count(*) FROM shrine.device_filevault_keys WHERE device_id = ?",
                    device.getId()));
        }

        /**
         * Purpose:
         * A key can never be filed under a device of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A key naming a device of another organization is refused")
        void deviceOfAnotherOrganization_isRefused() {
            // Arrange: another organization writes a key naming this organization's device.
            DeviceFileVaultKey key = aCurrentKey(otherOrganization, device);

            // Act: the key is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceFileVaultKeyRepository.saveAndFlush(key));

            // Assert: the composite device foreign key refused it.
            assertTrue(refusalReason(refusal).contains(DEVICE_FOREIGN_KEY));
        }

        /**
         * Purpose:
         * A key is superseded only after it was escrowed.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A key superseded before it was escrowed is refused")
        void supersededBeforeEscrow_isRefused() {
            // Arrange: a key whose superseded time lies before its escrow.
            DeviceFileVaultKey key = aCurrentKey(organization, device);
            key.setSupersededAt(ESCROWED_AT.minusSeconds(60));

            // Act: the key is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceFileVaultKeyRepository.saveAndFlush(key));

            // Assert: the superseded check refused it.
            assertTrue(refusalReason(refusal).contains(SUPERSEDED_CHECK));
        }
    }

    /**
     * Purpose:
     * Reading the current key of a device of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Reading the current key of a device")
    class FindByDeviceIdAndOrganizationIdAndSupersededAtIsNull {

        /**
         * Purpose:
         * The current key is the one no newer key replaced.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Only the key that was not superseded comes back")
        void onlyTheKeyThatWasNotSuperseded_comesBack() {
            // Arrange
            // The Mac has a superseded key and a current one.
            DeviceFileVaultKey previous = aCurrentKey(organization, device);
            previous.setSupersededAt(Instant.parse("2026-12-20T10:00:00Z"));
            deviceFileVaultKeyRepository.saveAndFlush(previous);
            DeviceFileVaultKey current = deviceFileVaultKeyRepository.saveAndFlush(aCurrentKey(organization, device));
            // Another Mac of the organization has a current key too.
            deviceFileVaultKeyRepository.saveAndFlush(aCurrentKey(organization, saveDevice(organization)));

            // Act: the current key of the Mac is read.
            Optional<DeviceFileVaultKey> found = deviceFileVaultKeyRepository
                    .findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(device.getId(), organization.getId());

            // Assert: it is the current key of this Mac.
            assertTrue(found.isPresent());
            assertEquals(current.getId(), found.get().getId());
        }

        /**
         * Purpose:
         * Another organization reads no key of this organization's device.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Another organization finds no key")
        void anotherOrganization_findsNoKey() {
            // Arrange: the organization's Mac has a current key.
            deviceFileVaultKeyRepository.saveAndFlush(aCurrentKey(organization, device));

            // Act: another organization reads the current key of the device.
            Optional<DeviceFileVaultKey> found = deviceFileVaultKeyRepository
                    .findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(device.getId(), otherOrganization.getId());

            // Assert: nothing comes back.
            assertTrue(found.isEmpty());
        }
    }

    /**
     * Purpose:
     * Telling whether a device of the organization has a current key, for the device page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Telling whether a device has a current key")
    class ExistsByDeviceIdAndOrganizationIdAndSupersededAtIsNull {

        /**
         * Purpose:
         * Only a key no newer key replaced counts, and only in the device's own organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("Only a current key counts, and only in the device's own organization")
        void currentKeyInItsOrganization_counts() {
            // Arrange: the Mac has a current key; a second Mac has only a superseded one.
            deviceFileVaultKeyRepository.saveAndFlush(aCurrentKey(organization, device));
            Device supersededOnly = saveDevice(organization);
            DeviceFileVaultKey previous = aCurrentKey(organization, supersededOnly);
            previous.setSupersededAt(Instant.parse("2026-12-20T10:00:00Z"));
            deviceFileVaultKeyRepository.saveAndFlush(previous);

            // Act: each Mac is asked about, and the first one also by another organization.
            boolean currentKeyHeld = deviceFileVaultKeyRepository
                    .existsByDeviceIdAndOrganizationIdAndSupersededAtIsNull(device.getId(), organization.getId());
            boolean supersededKeyHeld = deviceFileVaultKeyRepository
                    .existsByDeviceIdAndOrganizationIdAndSupersededAtIsNull(supersededOnly.getId(),
                            organization.getId());
            boolean heldForAnotherOrganization = deviceFileVaultKeyRepository
                    .existsByDeviceIdAndOrganizationIdAndSupersededAtIsNull(device.getId(),
                            otherOrganization.getId());

            // Assert: only the current key in its own organization counts.
            assertTrue(currentKeyHeld);
            assertFalse(supersededKeyHeld);
            assertFalse(heldForAnotherOrganization);
        }
    }

    /**
     * Purpose:
     * Reading which devices of the organization have a current key, for the device list and the device rules.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Finding the devices with a current key")
    class FindDeviceIdsWithCurrentKey {

        /**
         * Purpose:
         * The devices of the organization with a current key come back; a device with only a superseded key, a
         * device without a key and another organization's device do not.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("Answers the organization's devices with a current key only")
        void devicesWithCurrentKey_comeBackInTheirOrganizationOnly() {
            // Arrange: a Mac with a superseded and a current key, one with only a superseded key, one without a
            // key, and a Mac of another organization with a current key.
            DeviceFileVaultKey previous = aCurrentKey(organization, device);
            previous.setSupersededAt(Instant.parse("2026-12-20T10:00:00Z"));
            deviceFileVaultKeyRepository.saveAndFlush(previous);
            deviceFileVaultKeyRepository.saveAndFlush(aCurrentKey(organization, device));
            Device supersededOnly = saveDevice(organization);
            DeviceFileVaultKey supersededKey = aCurrentKey(organization, supersededOnly);
            supersededKey.setSupersededAt(Instant.parse("2026-12-20T10:00:00Z"));
            deviceFileVaultKeyRepository.saveAndFlush(supersededKey);
            saveDevice(organization);
            deviceFileVaultKeyRepository.saveAndFlush(aCurrentKey(otherOrganization,
                    saveDevice(otherOrganization)));

            // Act: the organization's devices with a current key are read.
            Set<UUID> devicesWithKey = deviceFileVaultKeyRepository.findDeviceIdsWithCurrentKey(organization.getId());

            // Assert: only the first Mac comes back, once.
            assertEquals(Set.of(device.getId()), devicesWithKey);
        }
    }

    /**
     * Purpose:
     * Deleting an organization, the only path that removes key rows.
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
         * The delete rules never block the deletion of an organization, and its keys go with it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Deleting the organization deletes its keys")
        void organizationDeleted_deletesKeys() {
            // Arrange: the Mac has a current key.
            deviceFileVaultKeyRepository.saveAndFlush(aCurrentKey(organization, device));

            // Act: the organization is deleted.
            jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organization.getId());

            // Assert: no key of it is left.
            assertEquals(0L, count("SELECT count(*) FROM shrine.device_filevault_keys WHERE organization_id = ?",
                    organization.getId()));
        }
    }
}
