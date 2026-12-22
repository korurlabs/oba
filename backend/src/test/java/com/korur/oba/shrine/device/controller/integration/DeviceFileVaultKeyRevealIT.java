package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reveals a FileVault recovery key through the API against the Flyway-migrated schema: the escrow pair
 * is generated at test time, stored as the connection stores it, and the key escrowed to it as a Mac
 * escrows it. A managed Mac is asked to rotate the revealed key.
 */
class DeviceFileVaultKeyRevealIT extends ObaIntegrationTest {

    private static final Instant TEN_YEARS_ON = Instant.now().plus(3650, ChronoUnit.DAYS);
    private static final Credential ESCROW = AppleCredentialTestData.rsa("Ulak FileVault Escrow", TEN_YEARS_ON);
    private static final String RECOVERY_KEY = "AAAA-BBBB-CCCC-DDDD-EEEE-FFFF";
    private static final String REASON_BODY = "{\"reason\":\"The user is locked out\"}";
    private static final String REVEALS_OF_ORGANIZATION =
            "SELECT count(*) FROM shrine.device_secret_reveals WHERE organization_id = ?";
    private static final String AUDITS_OF_DEVICE = "SELECT count(*) FROM dojo.audit_logs WHERE entity_id = ? "
            + "AND action = 'DEVICE_FILEVAULT_KEY_REVEALED'";
    private static final String ROTATIONS_OF_DEVICE = "SELECT count(*) FROM shrine.device_commands "
            + "WHERE device_id = ? AND request_type = 'ROTATE_FILEVAULT_KEY'";
    private static final String OWNER_EMAILS_OF_DEVICE = "SELECT count(*) FROM shrine.outbox_events "
            + "WHERE event_type = 'ULAK_DEVICE_OWNER_EMAIL' AND payload LIKE ?";

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private AESEncryptionService aesEncryptionService;

    private Organization organization;
    private User owner;
    private User admin;
    private Device device;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        grantEveryAppToEveryone(organization);
        String domain = uniqueDomain();
        owner = createActiveMember(organization, domain, OrganizationMemberRole.OWNER).getUser();
        createActiveMember(organization, domain, OrganizationMemberRole.OWNER);
        admin = createActiveMember(organization, domain, OrganizationMemberRole.ADMIN).getUser();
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
        String recoveryKeyCms = Base64.getEncoder().encodeToString(AbmTestData.envelope(
                RECOVERY_KEY.getBytes(StandardCharsets.UTF_8), ESCROW.certificate()));
        deviceFileVaultKeyRepository.saveAndFlush(DeviceFileVaultKey.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .recoveryKeyCmsEncrypted(aesEncryptionService.encrypt(recoveryKeyCms))
                .escrowedAt(Instant.now())
                .build());
    }

    /**
     * The Mac is managed through an ACTIVE enrollment, so it can be asked to rotate its key. It enrolled a day
     * before it escrowed the key, so the key counts under this enrollment.
     */
    private DeviceEnrollment anActiveEnrollment() {
        return deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .status(DeviceEnrollmentStatus.ACTIVE)
                .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .identityCertificateNotAfter(Instant.now().plus(365, ChronoUnit.DAYS))
                .attestedSerialNumber(device.getSerialNumber())
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .enrolledAt(Instant.now().minus(1, ChronoUnit.DAYS))
                .build());
    }

    private ResultActions reveal(User user, UUID deviceId, String body) throws Exception {
        return mockMvc.perform(post("/devices/" + deviceId + "/filevault-key/reveal")
                .with(jwtOf(user))
                .header(CommonConstant.HEADER_ORGANIZATION_ID, organization.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Nested
    @DisplayName("POST /devices/{deviceId}/filevault-key/reveal")
    class RevealFileVaultKey {

        @Test
        @DisplayName("An OWNER gets the key, not cached, with one reveal row, one audit row and an email per OWNER")
        void owner_getsTheKeyWithTrail() throws Exception {
            // Act and Assert: the key comes back once and must not be stored.
            reveal(owner, device.getId(), REASON_BODY)
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(jsonPath("$.data.recoveryKey").value(RECOVERY_KEY));

            // Assert: the trail, none of it with the key.
            assertEquals(1L, count(REVEALS_OF_ORGANIZATION, organization.getId()));
            assertEquals(1L, count(AUDITS_OF_DEVICE, device.getId()));
            assertEquals(0L, count("SELECT count(*) FROM dojo.audit_logs WHERE entity_id = ? "
                    + "AND new_values::text LIKE ?", device.getId(), "%" + RECOVERY_KEY + "%"));
            assertEquals(2L, count(OWNER_EMAILS_OF_DEVICE, "%" + device.getSerialNumber() + "%"));
            assertEquals(0L, count(OWNER_EMAILS_OF_DEVICE, "%" + RECOVERY_KEY + "%"));
        }

        @Test
        @DisplayName("A Mac that is no longer managed reveals its key without a rotation, and says so")
        void unmanagedMac_revealsWithoutRotation() throws Exception {
            // Act and Assert: the key comes back, and no rotation was requested.
            reveal(owner, device.getId(), REASON_BODY)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.rotationRequested").value(false));

            // Assert: no command was queued, and the audit row says no rotation was requested.
            assertEquals(0L, count(ROTATIONS_OF_DEVICE, device.getId()));
            assertEquals(1L, count(AUDITS_OF_DEVICE + " AND new_values ->> 'rotationRequested' = 'false'",
                    device.getId()));
        }

        @Test
        @DisplayName("A managed Mac gets one RotateFileVaultKey per open rotation, requested by the OWNER, stored "
                + "encrypted, and the response and audit say rotation was requested")
        void managedMac_queuesOneRotation() throws Exception {
            // Arrange: the Mac is managed.
            DeviceEnrollment enrollment = anActiveEnrollment();

            // Act: the OWNER reveals the key twice while the first rotation still waits for the Mac.
            reveal(owner, device.getId(), REASON_BODY)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.rotationRequested").value(true));
            reveal(owner, device.getId(), REASON_BODY)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.rotationRequested").value(true));

            // Assert: one queued rotation for the ACTIVE enrollment, naming the OWNER who asked.
            assertEquals(1L, count(ROTATIONS_OF_DEVICE + " AND status = 'QUEUED' AND enrollment_id = ? "
                    + "AND requested_by_user_id = ?", device.getId(), enrollment.getId(), owner.getId()));
            // Assert: its payload holds the revealed key and the escrow certificate, and only encrypted.
            String storedPayload = jdbcTemplate.queryForObject("SELECT payload_plist_encrypted FROM "
                    + "shrine.device_commands WHERE device_id = ? AND request_type = 'ROTATE_FILEVAULT_KEY'",
                    String.class, device.getId());
            assertTrue(!storedPayload.contains(RECOVERY_KEY));
            String payload = aesEncryptionService.decrypt(storedPayload);
            assertTrue(payload.contains(RECOVERY_KEY));
            assertTrue(payload.contains("ReplyEncryptionCertificate"));
            // Assert: both audit rows say rotation was requested, and neither holds the key.
            assertEquals(2L, count(AUDITS_OF_DEVICE + " AND new_values ->> 'rotationRequested' = 'true'",
                    device.getId()));
            assertEquals(0L, count("SELECT count(*) FROM dojo.audit_logs WHERE entity_id = ? "
                    + "AND new_values::text LIKE ?", device.getId(), "%" + RECOVERY_KEY + "%"));
        }

        @Test
        @DisplayName("An ADMIN is refused with 403 and nothing is revealed or recorded")
        void admin_isRefused() throws Exception {
            // Act and Assert
            reveal(admin, device.getId(), REASON_BODY)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.data").doesNotExist());
            assertEquals(0L, count(REVEALS_OF_ORGANIZATION, organization.getId()));
            assertEquals(0L, count(AUDITS_OF_DEVICE, device.getId()));
        }

        @Test
        @DisplayName("A request without a reason answers 422 and records nothing")
        void missingReason_isRefused() throws Exception {
            // Act and Assert
            reveal(owner, device.getId(), "{}").andExpect(status().isUnprocessableEntity());
            assertEquals(0L, count(REVEALS_OF_ORGANIZATION, organization.getId()));
        }

        @Test
        @DisplayName("A sixth reveal within the hour answers 429 without a key and records nothing more")
        void sixthReveal_isRefused() throws Exception {
            // Arrange: five reveals spend the budget.
            for (int reveal = 0; reveal < 5; reveal++) {
                reveal(owner, device.getId(), REASON_BODY).andExpect(status().isOk());
            }

            // Act and Assert
            reveal(owner, device.getId(), REASON_BODY)
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.data").doesNotExist());
            assertEquals(5L, count(REVEALS_OF_ORGANIZATION, organization.getId()));
            assertEquals(5L, count(AUDITS_OF_DEVICE, device.getId()));
        }

        @Test
        @DisplayName("A device of another organization answers 404 DEV_NOT_001")
        void deviceOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange: a Mac of another organization.
            Organization otherOrganization = createOrganization();
            Device otherDevice = deviceRepository.saveAndFlush(Device.builder()
                    .organizationId(otherOrganization.getId())
                    .serialNumber("C02" + uniqueSuffix().toUpperCase())
                    .build());

            // Act and Assert
            reveal(owner, otherDevice.getId(), REASON_BODY)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
        }
    }
}
