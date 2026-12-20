package com.korur.oba.shrine.device.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Purpose:
 * Runs FileVault recovery key escrow through the service against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * A rotation writes the superseded key before the new current key; only the real database shows that
 * the one-current-key index accepts that order, and that the stored value is never the CMS itself.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class DeviceFileVaultKeyEscrowIT extends ObaIntegrationTest {

    private static final String FIRST_CMS = "first-recovery-key-cms-that-must-never-be-printed";
    private static final String ROTATED_CMS = "rotated-recovery-key-cms-that-must-never-be-printed";
    private static final String KEYS_OF_DEVICE = "SELECT recovery_key_cms_encrypted, superseded_at "
            + "FROM shrine.device_filevault_keys WHERE device_id = ? ORDER BY escrowed_at, superseded_at NULLS LAST";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceFileVaultKeyService deviceFileVaultKeyService;

    @Autowired
    private AESEncryptionService aesEncryptionService;

    private Organization organization;
    private Device device;

    /**
     * Purpose:
     * Makes an organization of its own with a managed Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        device = deviceRepository.saveAndFlush(Device.builder()
                .organizationId(organization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
    }

    /**
     * Purpose:
     * Escrowing keys a Mac reports over time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Escrowing a reported recovery key")
    class Escrow {

        /**
         * Purpose:
         * A rotation keeps the first key superseded and stores the rotated key as current, wrapped.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A rotated key becomes current and the first key is kept superseded")
        void rotatedKey_becomesCurrentAndKeepsTheFirstKey() {
            // Arrange: the Mac escrowed its first key.
            deviceFileVaultKeyService.escrow(organization.getId(), device.getId(), FIRST_CMS);

            // Act: the Mac reports a rotated key.
            deviceFileVaultKeyService.escrow(organization.getId(), device.getId(), ROTATED_CMS);

            // Assert
            List<Map<String, Object>> keys = jdbcTemplate.queryForList(KEYS_OF_DEVICE, device.getId());
            assertEquals(2, keys.size());
            // The first key is kept and superseded.
            assertNotNull(keys.get(0).get("superseded_at"));
            String storedFirst = (String) keys.get(0).get("recovery_key_cms_encrypted");
            assertEquals(FIRST_CMS, aesEncryptionService.decrypt(storedFirst));
            // The rotated key is current, stored wrapped and never as the CMS itself.
            assertNull(keys.get(1).get("superseded_at"));
            String storedRotated = (String) keys.get(1).get("recovery_key_cms_encrypted");
            assertNotEquals(ROTATED_CMS, storedRotated);
            assertEquals(ROTATED_CMS, aesEncryptionService.decrypt(storedRotated));
        }

        /**
         * Purpose:
         * The same key reported at every security check is stored once.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The same key reported twice is stored once")
        void sameKeyReportedTwice_isStoredOnce() {
            // Arrange: the Mac escrowed its key.
            deviceFileVaultKeyService.escrow(organization.getId(), device.getId(), FIRST_CMS);

            // Act: the Mac reports the same key again.
            deviceFileVaultKeyService.escrow(organization.getId(), device.getId(), FIRST_CMS);

            // Assert: one current key and nothing superseded.
            assertEquals(1L, count("SELECT count(*) FROM shrine.device_filevault_keys WHERE device_id = ?",
                    device.getId()));
        }
    }
}
