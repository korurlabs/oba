package com.korur.oba.shrine.device.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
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
 * the one-current-key index accepts that order, and that the stored value is never the CMS itself. The
 * escrow pair is generated at test time and the keys are encrypted to it as a Mac encrypts them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
class DeviceFileVaultKeyEscrowIT extends ObaIntegrationTest {

    private static final Instant TEN_YEARS_ON = Instant.now().plus(3650, ChronoUnit.DAYS);
    private static final Credential ESCROW = AppleCredentialTestData.rsa("Ulak FileVault Escrow", TEN_YEARS_ON);
    private static final Credential OTHER_ESCROW = AppleCredentialTestData.rsa("Other Escrow", TEN_YEARS_ON);
    // Each envelope has its own content key, so the two CMS values differ.
    private static final String FIRST_CMS = escrowedTo(ESCROW, "TEST-ONLY-0000-0000-0000-0001");
    private static final String ROTATED_CMS = escrowedTo(ESCROW, "TEST-ONLY-0000-0000-0000-0002");
    private static final String KEYS_OF_DEVICE = "SELECT recovery_key_cms_encrypted, superseded_at "
            + "FROM shrine.device_filevault_keys WHERE device_id = ? ORDER BY escrowed_at, superseded_at NULLS LAST";

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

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
        appleConnectionRepository.saveAndFlush(AppleConnection.builder()
                .organizationId(organization.getId())
                .deviceCaCertificate("device-ca-certificate")
                .deviceCaKeyEncrypted("device-ca-key")
                .deviceCaNotAfter(TEN_YEARS_ON)
                .profileSigningCertificate("profile-signing-certificate")
                .profileSigningKeyEncrypted("profile-signing-key")
                .profileSigningNotAfter(TEN_YEARS_ON)
                .filevaultEscrowCertificate(ESCROW.certificatePem())
                .filevaultEscrowKeyEncrypted(aesEncryptionService.encrypt(ESCROW.pkcs8KeyPem()))
                .filevaultEscrowNotAfter(TEN_YEARS_ON)
                .abmCertificate("abm-certificate")
                .abmKeyEncrypted("abm-key")
                .abmNotAfter(TEN_YEARS_ON)
                .build());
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
         * A key a Mac escrowed to another server's certificate never replaces the key Ulak can reveal.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A key escrowed to another certificate is not stored and the first key stays current")
        void keyForAnotherCertificate_keepsTheFirstKey() {
            // Arrange: the Mac escrowed its first key to the organization's certificate.
            deviceFileVaultKeyService.escrow(organization.getId(), device.getId(), FIRST_CMS);

            // Act: the Mac reports a key encrypted to another server's certificate.
            deviceFileVaultKeyService.escrow(organization.getId(), device.getId(),
                    escrowedTo(OTHER_ESCROW, "TEST-ONLY-0000-0000-0000-0003"));

            // Assert: the first key is the only one and still current.
            List<Map<String, Object>> keys = jdbcTemplate.queryForList(KEYS_OF_DEVICE, device.getId());
            assertEquals(1, keys.size());
            assertNull(keys.get(0).get("superseded_at"));
            String storedFirst = (String) keys.get(0).get("recovery_key_cms_encrypted");
            assertEquals(FIRST_CMS, aesEncryptionService.decrypt(storedFirst));
        }

        /**
         * Purpose:
         * A key for the organization's certificate that a reveal would refuse never replaces one it shows.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A malformed key escrowed to the organization's certificate is not stored and the first key stays current")
        void malformedKeyForTheEscrowCertificate_keepsTheFirstKey() {
            // Arrange: the Mac escrowed its first key to the organization's certificate.
            deviceFileVaultKeyService.escrow(organization.getId(), device.getId(), FIRST_CMS);

            // Act: the Mac reports an envelope for the same certificate whose text is no recovery key.
            deviceFileVaultKeyService.escrow(organization.getId(), device.getId(),
                    escrowedTo(ESCROW, "not-a-recovery-key"));

            // Assert: the first key is the only one and still current.
            List<Map<String, Object>> keys = jdbcTemplate.queryForList(KEYS_OF_DEVICE, device.getId());
            assertEquals(1, keys.size());
            assertNull(keys.get(0).get("superseded_at"));
            String storedFirst = (String) keys.get(0).get("recovery_key_cms_encrypted");
            assertEquals(FIRST_CMS, aesEncryptionService.decrypt(storedFirst));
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

    /**
     * Purpose:
     * Encrypts a recovery key to a certificate as a Mac does, as the base64 of the CMS envelope.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param recipient   the escrow pair whose certificate the key is encrypted to
     * @param recoveryKey the recovery key in clear
     * @return the base64 CMS the Mac would report
     */
    private static String escrowedTo(Credential recipient, String recoveryKey) {
        return Base64.getEncoder().encodeToString(AbmTestData.envelope(
                recoveryKey.getBytes(StandardCharsets.UTF_8), recipient.certificate()));
    }
}
