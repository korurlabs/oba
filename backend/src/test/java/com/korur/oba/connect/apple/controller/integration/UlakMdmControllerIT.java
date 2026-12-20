package com.korur.oba.connect.apple.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import com.dd.plist.NSData;
import com.dd.plist.NSNumber;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.UlakMdmPlistTestData;
import com.korur.oba.connect.apple.fixture.UlakMdmSignatureTestData;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Sends signed check-in messages through the whole stack: the Ulak MDM security chain, the plist reader,
 * the check-in state machine and the migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The device CA, the Mac's identity and every signature are made at test time, so no key or certificate
 * lives in the repository. Each test makes its own organization, connection, device and enrollment.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class UlakMdmControllerIT extends ObaIntegrationTest {

    private static final String TOPIC = "com.apple.mgmt.External.ulak-it";
    private static final String UDID = "00008112-ULAK-IT-UDID";
    private static final String CHECK_IN_CONTENT_TYPE = "application/x-apple-aspen-mdm-checkin";
    private static final byte[] PUSH_TOKEN = {0x0a, 0x1b, 0x2c, 0x3d};
    private static final Instant FAR_FUTURE = Instant.parse("2036-12-20T00:00:00Z");
    private static final AppleCredentialTestData.Credential DEVICE_CA = UlakMdmSignatureTestData.deviceCa();
    private static final AppleCredentialTestData.Credential IDENTITY = UlakMdmSignatureTestData.identity(DEVICE_CA);

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    private AppleConnection connection;
    private Device device;
    private DeviceEnrollment enrollment;

    @DynamicPropertySource
    static void deviceOrigin(DynamicPropertyRegistry registry) {
        registry.add("oba.integrations.apple.acme-base-url", () -> "https://ulak.test");
    }

    @BeforeEach
    void setUp() {
        Organization organization = createOrganization();
        connection = appleConnectionRepository.saveAndFlush(AppleConnection.builder()
                .organizationId(organization.getId())
                .deviceCaCertificate(DEVICE_CA.certificatePem())
                .deviceCaKeyEncrypted("device-ca-key")
                .deviceCaNotAfter(FAR_FUTURE)
                .profileSigningCertificate("profile-signing-certificate")
                .profileSigningKeyEncrypted("profile-signing-key")
                .profileSigningNotAfter(FAR_FUTURE)
                .filevaultEscrowCertificate("filevault-escrow-certificate")
                .filevaultEscrowKeyEncrypted("filevault-escrow-key")
                .filevaultEscrowNotAfter(FAR_FUTURE)
                .abmCertificate("abm-certificate")
                .abmKeyEncrypted("abm-key")
                .abmNotAfter(FAR_FUTURE)
                .apnsTopic(TOPIC)
                .build());
        device = deviceRepository.saveAndFlush(Device.builder()
                .organizationId(organization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
        enrollment = saveEnrollment(IDENTITY, DeviceEnrollmentStatus.PENDING);
    }

    private DeviceEnrollment saveEnrollment(AppleCredentialTestData.Credential identity,
            DeviceEnrollmentStatus enrollmentStatus) {
        return deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(device.getOrganizationId())
                .deviceId(device.getId())
                .status(enrollmentStatus)
                .identityCertificateSha256(UlakMdmSignatureTestData.fingerprint(identity.certificate()))
                .identityCertificateNotAfter(identity.certificate().getNotAfter().toInstant())
                .attestedSerialNumber(device.getSerialNumber())
                .attestedUdid(UDID)
                .build());
    }

    private byte[] authenticateBody(String serialNumber) {
        return UlakMdmPlistTestData.body(UlakMdmPlistTestData.message("Authenticate", "Topic", TOPIC,
                "SerialNumber", serialNumber, "UDID", UDID, "OSVersion", "15.2", "BuildVersion", "24C101",
                "Model", "Mac14,2", "DeviceName", "Ulak IT Mac"));
    }

    private static byte[] tokenUpdateBody() {
        return UlakMdmPlistTestData.body(UlakMdmPlistTestData.message("TokenUpdate", "Topic", TOPIC,
                "Token", new NSData(PUSH_TOKEN), "PushMagic", "push-magic-of-the-it-mac",
                "AwaitingConfiguration", new NSNumber(false)));
    }

    private static byte[] checkOutBody() {
        return UlakMdmPlistTestData.body(UlakMdmPlistTestData.message("CheckOut", "Topic", TOPIC));
    }

    private MockHttpServletRequestBuilder checkIn(byte[] body) {
        return put("/ulak/mdm/{connectionId}/checkin", connection.getId())
                .contentType(CHECK_IN_CONTENT_TYPE)
                .content(body);
    }

    private ResultActions sendSigned(AppleCredentialTestData.Credential identity, byte[] body) throws Exception {
        return mockMvc.perform(checkIn(body).header(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER,
                UlakMdmSignatureTestData.sign(identity, body)));
    }

    private DeviceEnrollment reloadEnrollment() {
        return deviceEnrollmentRepository.findById(enrollment.getId()).orElseThrow();
    }

    @Nested
    @DisplayName("The enrollment lifecycle")
    class Lifecycle {

        @Test
        @DisplayName("Authenticate, TokenUpdate and CheckOut move the enrollment and the device and are audited")
        void authenticatesActivatesAndChecksOut() throws Exception {
            sendSigned(IDENTITY, authenticateBody(device.getSerialNumber())).andExpect(status().isOk());
            assertEquals(DeviceEnrollmentStatus.AUTHENTICATED, reloadEnrollment().getStatus());
            assertEquals("15.2", deviceRepository.findById(device.getId()).orElseThrow().getOsVersion());

            sendSigned(IDENTITY, tokenUpdateBody()).andExpect(status().isOk());
            DeviceEnrollment active = reloadEnrollment();
            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
            assertEquals(HexFormat.of().formatHex(PUSH_TOKEN), active.getPushToken());
            assertEquals(TOPIC, active.getPushTopic());
            assertEquals(DeviceStatus.ENROLLED, deviceRepository.findById(device.getId()).orElseThrow().getStatus());

            sendSigned(IDENTITY, checkOutBody()).andExpect(status().isOk());
            DeviceEnrollment checkedOut = reloadEnrollment();
            assertEquals(DeviceEnrollmentStatus.INACTIVE, checkedOut.getStatus());
            assertEquals(DeviceDeactivationReason.CHECKED_OUT, checkedOut.getDeactivationReason());
            assertEquals(DeviceStatus.UNENROLLED,
                    deviceRepository.findById(device.getId()).orElseThrow().getStatus());

            Integer auditRows = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM dojo.audit_logs WHERE entity_id = ? AND user_id IS NULL", Integer.class,
                    enrollment.getId());
            assertEquals(3, auditRows);
        }

        @Test
        @DisplayName("A TokenUpdate on a PENDING first enrollment answers 401 and stores nothing")
        void tokenUpdateBeforeAuthenticateIsRefused() throws Exception {
            sendSigned(IDENTITY, tokenUpdateBody()).andExpect(status().isUnauthorized());

            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
            assertNull(reloadEnrollment().getPushToken());
        }

        @Test
        @DisplayName("Authenticate with another serial number answers 401")
        void otherSerialIsRefused() throws Exception {
            sendSigned(IDENTITY, authenticateBody("C02OTHERMAC")).andExpect(status().isUnauthorized());

            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("An unsigned message answers 401")
        void unsignedIsRefused() throws Exception {
            mockMvc.perform(checkIn(authenticateBody(device.getSerialNumber()))).andExpect(status().isUnauthorized());

            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
        }

        @Test
        @DisplayName("A message signed by an identity of another CA answers 401")
        void foreignSignerIsRefused() throws Exception {
            AppleCredentialTestData.Credential foreignIdentity =
                    UlakMdmSignatureTestData.identity(UlakMdmSignatureTestData.deviceCa());

            sendSigned(foreignIdentity, authenticateBody(device.getSerialNumber()))
                    .andExpect(status().isUnauthorized());

            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
        }

        @Test
        @DisplayName("A signed body that is not well-formed answers 400 APL_API_017")
        void malformedBodyIsRefused() throws Exception {
            byte[] body = "<plist><dict><key>MessageType</key>".getBytes(StandardCharsets.UTF_8);

            sendSigned(IDENTITY, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("APL_API_017"));
        }

        @Test
        @DisplayName("A signed body declaring an external entity answers 400 and resolves nothing")
        void externalEntityIsRefused() throws Exception {
            byte[] body = ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<!DOCTYPE plist [<!ENTITY leak SYSTEM \"file:///etc/hostname\">]>\n"
                    + "<plist version=\"1.0\"><dict><key>MessageType</key><string>&leak;</string></dict></plist>")
                    .getBytes(StandardCharsets.UTF_8);

            sendSigned(IDENTITY, body).andExpect(status().isBadRequest());

            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
        }

        @Test
        @DisplayName("UserAuthenticate answers 410 DEV_STA_003")
        void userAuthenticateIsGone() throws Exception {
            byte[] body = UlakMdmPlistTestData.body(UlakMdmPlistTestData.message("UserAuthenticate",
                    "UserID", UUID.randomUUID().toString()));

            sendSigned(IDENTITY, body).andExpect(status().isGone())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_003"));
        }
    }
}
