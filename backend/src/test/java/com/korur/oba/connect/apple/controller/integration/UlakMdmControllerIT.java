package com.korur.oba.connect.apple.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSData;
import com.dd.plist.NSDictionary;
import com.dd.plist.NSNumber;
import com.dd.plist.PropertyListParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.UlakMdmPlistTestData;
import com.korur.oba.connect.apple.fixture.UlakMdmSignatureTestData;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.constant.DeviceCheckInConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceUpdateDeclarationConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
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
 * @updated 2026-12-24
 */
class UlakMdmControllerIT extends ObaIntegrationTest {

    private static final String TOPIC = "com.apple.mgmt.External.ulak-it";
    private static final String UDID = "00008112-ULAK-IT-UDID";
    private static final String CHECK_IN_CONTENT_TYPE = "application/x-apple-aspen-mdm-checkin";
    private static final byte[] PUSH_TOKEN = {0x0a, 0x1b, 0x2c, 0x3d};
    private static final String OLDER_PUSH_TOKEN = "0a0b0c0d";
    private static final Instant FAR_FUTURE = Instant.parse("2036-12-20T00:00:00Z");
    private static final AppleCredentialTestData.Credential DEVICE_CA = UlakMdmSignatureTestData.deviceCa();
    // A real profile signer and escrow certificate, so a promotion can regenerate and sign the baseline profiles.
    private static final AppleCredentialTestData.Credential PROFILE_SIGNER =
            AppleCredentialTestData.rsa("Ulak Profile Signing", FAR_FUTURE);
    private static final AppleCredentialTestData.Credential ESCROW =
            AppleCredentialTestData.rsa("Ulak FileVault Escrow", FAR_FUTURE);
    private static final String BASELINE_PROFILES = "SELECT version || ':' || signed_profile_base64 "
            + "FROM shrine.device_profiles WHERE organization_id = ? AND identifier LIKE 'com.korur.ulak.baseline.%' "
            + "ORDER BY identifier";
    private static final String UPDATE_DECLARATIONS = "SELECT identifier || ':' || server_token "
            + "FROM shrine.device_declarations WHERE organization_id = ? AND identifier IN (?, ?) ORDER BY identifier";

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private DeviceCommandRepository deviceCommandRepository;

    @Autowired
    private DeviceProfileRepository deviceProfileRepository;

    @Autowired
    private AESEncryptionService aesEncryptionService;

    // Runs the parallel message that holds the device row, in a transaction of its own.
    @Autowired
    private PlatformTransactionManager transactionManager;

    // A new identity per test: its fingerprint is unique across the shared database.
    private AppleCredentialTestData.Credential identity;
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
                .profileSigningCertificate(PROFILE_SIGNER.certificatePem())
                .profileSigningKeyEncrypted(aesEncryptionService.encrypt(PROFILE_SIGNER.pkcs8KeyPem()))
                .profileSigningNotAfter(FAR_FUTURE)
                .filevaultEscrowCertificate(ESCROW.certificatePem())
                .filevaultEscrowKeyEncrypted(aesEncryptionService.encrypt(ESCROW.pkcs8KeyPem()))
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
        identity = UlakMdmSignatureTestData.identity(DEVICE_CA);
        enrollment = saveEnrollment(identity, DeviceEnrollmentStatus.PENDING, null);
        // The organization's baseline profiles were stored for an earlier Mac, with content from before a baseline
        // change; a ProfileList answer of an ACTIVE Mac uses them as they are, a promotion without another ACTIVE
        // Mac regenerates them.
        for (String identifier : DeviceConstant.BASELINE_PROFILE_INSTALL_ORDER) {
            deviceProfileRepository.saveAndFlush(DeviceProfile.builder()
                    .organizationId(organization.getId())
                    .identifier(identifier)
                    .displayName(identifier)
                    .version(1)
                    .payloadPlist("<plist/>")
                    .payloadSha256("b".repeat(64))
                    .signedProfileBase64("c2lnbmVk")
                    .build());
        }
    }

    private DeviceEnrollment saveEnrollment(AppleCredentialTestData.Credential signer,
            DeviceEnrollmentStatus enrollmentStatus, UUID renewsEnrollmentId) {
        return deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(device.getOrganizationId())
                .deviceId(device.getId())
                .status(enrollmentStatus)
                .identityCertificateSha256(UlakMdmSignatureTestData.fingerprint(signer.certificate()))
                .identityCertificateNotAfter(signer.certificate().getNotAfter().toInstant())
                .attestedSerialNumber(device.getSerialNumber())
                .attestedUdid(UDID)
                .renewsEnrollmentId(renewsEnrollmentId)
                .build());
    }

    /** The Mac's ACTIVE enrollment from before, with its own identity. */
    private DeviceEnrollment saveActiveEnrollment(AppleCredentialTestData.Credential signer) {
        DeviceEnrollment active = saveEnrollment(signer, DeviceEnrollmentStatus.ACTIVE, null);
        active.setEnrolledAt(Instant.now().minus(30, ChronoUnit.DAYS));
        active.setPushToken(OLDER_PUSH_TOKEN);
        return deviceEnrollmentRepository.saveAndFlush(active);
    }

    private DeviceCommand saveCommand(DeviceEnrollment owner, DeviceCommandRequestType requestType,
            DeviceCommandStatus commandStatus, Instant sentAt, Instant deadlineAt) {
        return deviceCommandRepository.saveAndFlush(DeviceCommand.builder()
                .organizationId(owner.getOrganizationId())
                .deviceId(owner.getDeviceId())
                .enrollmentId(owner.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(requestType)
                .status(commandStatus)
                .sentAt(sentAt)
                .deadlineAt(deadlineAt)
                .payloadPlistEncrypted("encrypted-payload")
                .build());
    }

    private DeviceCommand reloadCommand(DeviceCommand command) {
        return deviceCommandRepository.findById(command.getId()).orElseThrow();
    }

    private DeviceEnrollment reload(DeviceEnrollment stored) {
        return deviceEnrollmentRepository.findById(stored.getId()).orElseThrow();
    }

    private Integer countActiveEnrollments() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shrine.device_enrollments WHERE device_id = ? "
                + "AND status = 'ACTIVE'", Integer.class, device.getId());
    }

    private static byte[] tokenUpdateOfUserBody() {
        return UlakMdmPlistTestData.body(UlakMdmPlistTestData.message("TokenUpdate", "Topic", TOPIC,
                "Token", new NSData(PUSH_TOKEN), "PushMagic", "push-magic-of-the-it-mac",
                "UserID", UUID.randomUUID().toString(), "UserShortName", "it-user"));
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

    private ResultActions sendSigned(AppleCredentialTestData.Credential signer, byte[] body) throws Exception {
        return mockMvc.perform(checkIn(body).header(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER,
                UlakMdmSignatureTestData.sign(signer, body)));
    }

    private DeviceEnrollment reloadEnrollment() {
        return deviceEnrollmentRepository.findById(enrollment.getId()).orElseThrow();
    }

    /**
     * Sends a TokenUpdate while a parallel transaction holds the device row, as a CheckOut or another TokenUpdate
     * of the same Mac does, and lets that transaction change the enrollment and commit only once the TokenUpdate
     * waits on the row. The TokenUpdate has decided on the baseline lock by then, so it proves that its read
     * under the device-row lock sees the committed change. Returns the TokenUpdate's HTTP status.
     */
    private int tokenUpdateWhileDeviceRowHeld(String enrollmentChange) throws Exception {
        byte[] body = tokenUpdateBody();
        String signature = UlakMdmSignatureTestData.sign(identity, body);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        AtomicInteger holderPid = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            // The parallel message locks the device row first, as every check-in does.
            Future<?> holder = executor.submit(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult((TransactionStatus transaction) -> {
                        holderPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
                        jdbcTemplate.queryForObject("SELECT id FROM shrine.devices WHERE id = ? FOR UPDATE",
                                UUID.class, device.getId());
                        locked.countDown();
                        awaitOrFail(commit);
                        jdbcTemplate.update(enrollmentChange, enrollment.getId());
                    }));
            assertTrue(locked.await(30, TimeUnit.SECONDS), "the parallel message holds the device row");
            Future<Integer> tokenUpdate = executor.submit(() -> mockMvc.perform(checkIn(body)
                    .header(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER, signature)).andReturn().getResponse()
                    .getStatus());
            // Release the parallel message only once the TokenUpdate waits on the device row.
            awaitBlockedBy(holderPid.get());
            commit.countDown();
            holder.get(60, TimeUnit.SECONDS);
            return tokenUpdate.get(60, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    /** Waits until a session of this database waits on a lock the given backend holds; only PostgreSQL knows. */
    private void awaitBlockedBy(int holderPid) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (count("SELECT count(*) FROM pg_stat_activity WHERE ? = ANY (pg_blocking_pids(pid))", holderPid) == 0) {
            assertTrue(System.nanoTime() < deadline, "waiting for a session blocked by backend " + holderPid);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        }
    }

    /** Holds the parallel transaction until the test releases it, so a failed test never leaves the row locked. */
    private static void awaitOrFail(CountDownLatch latch) {
        try {
            if (!latch.await(60, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the test never released its transaction");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private Integer countInstallsOfEnrollment() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shrine.device_commands WHERE enrollment_id = ? "
                + "AND request_type = 'INSTALL_PROFILE'", Integer.class, enrollment.getId());
    }

    @Nested
    @DisplayName("The enrollment lifecycle")
    class Lifecycle {

        @Test
        @DisplayName("Authenticate, TokenUpdate and CheckOut move the enrollment and the device and are audited")
        void authenticateTokenUpdateCheckOut_moveEnrollmentAndAudit() throws Exception {
            // Arrange: a PENDING first enrollment of a known Mac, set up in setUp

            // Act and Assert: Authenticate records the Mac's facts and authenticates the enrollment
            sendSigned(identity, authenticateBody(device.getSerialNumber())).andExpect(status().isOk());
            assertEquals(DeviceEnrollmentStatus.AUTHENTICATED, reloadEnrollment().getStatus());
            assertEquals("15.2", deviceRepository.findById(device.getId()).orElseThrow().getOsVersion());

            // Act and Assert: TokenUpdate stores the push values and activates the enrollment
            sendSigned(identity, tokenUpdateBody()).andExpect(status().isOk());
            DeviceEnrollment active = reloadEnrollment();
            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
            assertEquals(HexFormat.of().formatHex(PUSH_TOKEN), active.getPushToken());
            assertEquals(TOPIC, active.getPushTopic());
            assertEquals(DeviceStatus.ENROLLED, deviceRepository.findById(device.getId()).orElseThrow().getStatus());
            // The new Mac's first inventory is queued with the promotion, not left to the daily run.
            List<String> queuedTypes = jdbcTemplate.queryForList(
                    "SELECT request_type FROM shrine.device_commands WHERE enrollment_id = ? AND status = 'QUEUED' "
                            + "AND profile_identifier IS NULL AND request_type <> 'DECLARATIVE_MANAGEMENT' "
                            + "ORDER BY request_type", String.class, enrollment.getId());
            assertEquals(List.of("DEVICE_INFORMATION", "SECURITY_INFO", "INSTALLED_APPLICATION_LIST",
                    "PROFILE_LIST"), queuedTypes);
            // So is every baseline profile and one declaration synchronisation.
            List<String> queuedProfiles = jdbcTemplate.queryForList("SELECT profile_identifier FROM "
                    + "shrine.device_commands WHERE enrollment_id = ? AND status = 'QUEUED' "
                    + "AND request_type = 'INSTALL_PROFILE' ORDER BY profile_identifier", String.class,
                    enrollment.getId());
            assertEquals(List.of(DeviceConstant.BASELINE_FILEVAULT_PROFILE_IDENTIFIER,
                    DeviceConstant.BASELINE_FILEVAULT_ESCROW_PROFILE_IDENTIFIER,
                    DeviceConstant.BASELINE_FIREWALL_PROFILE_IDENTIFIER,
                    DeviceConstant.BASELINE_PASSCODE_PROFILE_IDENTIFIER), queuedProfiles);
            assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shrine.device_commands "
                    + "WHERE enrollment_id = ? AND status = 'QUEUED' AND request_type = 'DECLARATIVE_MANAGEMENT'",
                    Integer.class, enrollment.getId()));

            // Act
            ResultActions checkOut = sendSigned(identity, checkOutBody());

            // Assert: CheckOut ends the enrollment and each of the three transitions is audited
            checkOut.andExpect(status().isOk());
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
        @DisplayName("A Mac enrolling with no other Mac ACTIVE gets regenerated profiles and the update declarations; "
                + "enrolling again with unchanged content keeps every version and token")
        void promotionWithoutAnotherActiveMac_regeneratesOnceThenKeepsVersions() throws Exception {
            // Arrange: the stored profiles predate a baseline change made while no Mac was ACTIVE.
            UUID organizationId = device.getOrganizationId();

            // Act: the Mac enrolls.
            sendSigned(identity, authenticateBody(device.getSerialNumber())).andExpect(status().isOk());
            sendSigned(identity, tokenUpdateBody()).andExpect(status().isOk());

            // Assert: every profile got a new version, and the declarations its synchronisation serves are stored.
            List<String> regenerated = jdbcTemplate.queryForList(BASELINE_PROFILES, String.class, organizationId);
            assertEquals(4, regenerated.size());
            for (String profile : regenerated) {
                assertTrue(profile.startsWith("2:"), profile);
            }
            List<String> declarations = jdbcTemplate.queryForList(UPDATE_DECLARATIONS, String.class, organizationId,
                    DeviceUpdateDeclarationConstant.ACTIVATION_IDENTIFIER,
                    DeviceUpdateDeclarationConstant.STATUS_SUBSCRIPTIONS_IDENTIFIER);
            assertEquals(2, declarations.size());

            // Act: the Mac leaves and enrolls again with a new identity, while the baseline stays the same.
            sendSigned(identity, checkOutBody()).andExpect(status().isOk());
            AppleCredentialTestData.Credential nextIdentity = UlakMdmSignatureTestData.identity(DEVICE_CA);
            DeviceEnrollment next = saveEnrollment(nextIdentity, DeviceEnrollmentStatus.PENDING, null);
            sendSigned(nextIdentity, authenticateBody(device.getSerialNumber())).andExpect(status().isOk());
            sendSigned(nextIdentity, tokenUpdateBody()).andExpect(status().isOk());

            // Assert: nothing was signed or tokenised again, and the new enrollment still gets every profile.
            assertEquals(regenerated, jdbcTemplate.queryForList(BASELINE_PROFILES, String.class, organizationId));
            assertEquals(declarations, jdbcTemplate.queryForList(UPDATE_DECLARATIONS, String.class, organizationId,
                    DeviceUpdateDeclarationConstant.ACTIVATION_IDENTIFIER,
                    DeviceUpdateDeclarationConstant.STATUS_SUBSCRIPTIONS_IDENTIFIER));
            assertEquals(4, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shrine.device_commands "
                    + "WHERE enrollment_id = ? AND request_type = 'INSTALL_PROFILE'", Integer.class, next.getId()));
        }

        @Test
        @DisplayName("A TokenUpdate on a PENDING first enrollment answers 401 and stores nothing")
        void tokenUpdateBeforeAuthenticate_answers401() throws Exception {
            // Arrange: the first enrollment is still PENDING, the Mac has not presented itself

            // Act
            ResultActions response = sendSigned(identity, tokenUpdateBody());

            // Assert: refused, and no push value is stored
            response.andExpect(status().isUnauthorized());
            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
            assertNull(reloadEnrollment().getPushToken());
        }

        @Test
        @DisplayName("Authenticate with another serial number answers 401")
        void authenticateWithOtherSerial_answers401() throws Exception {
            // Arrange: a serial number that is not the enrolled Mac's
            byte[] body = authenticateBody("C02OTHERMAC");

            // Act
            ResultActions response = sendSigned(identity, body);

            // Assert: refused, and the enrollment stays PENDING
            response.andExpect(status().isUnauthorized());
            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("An unsigned message answers 401")
        void unsignedMessage_answers401() throws Exception {
            // Arrange: a valid Authenticate without the signature header
            byte[] body = authenticateBody(device.getSerialNumber());

            // Act
            ResultActions response = mockMvc.perform(checkIn(body));

            // Assert: refused, and the enrollment stays PENDING
            response.andExpect(status().isUnauthorized());
            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
        }

        @Test
        @DisplayName("A message signed by an identity of another CA answers 401")
        void foreignSigner_answers401() throws Exception {
            // Arrange: an identity issued by a CA that is not the connection's device CA
            AppleCredentialTestData.Credential foreignIdentity =
                    UlakMdmSignatureTestData.identity(UlakMdmSignatureTestData.deviceCa());

            // Act
            ResultActions response = sendSigned(foreignIdentity, authenticateBody(device.getSerialNumber()));

            // Assert: refused, and the enrollment stays PENDING
            response.andExpect(status().isUnauthorized());
            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
        }

        @Test
        @DisplayName("A signed body that is not well-formed answers 400 APL_API_017")
        void malformedBody_answers400() throws Exception {
            // Arrange: a property list cut off mid-dictionary
            byte[] body = "<plist><dict><key>MessageType</key>".getBytes(StandardCharsets.UTF_8);

            // Act
            ResultActions response = sendSigned(identity, body);

            // Assert: refused as unreadable
            response.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("APL_API_017"));
        }

        @Test
        @DisplayName("A signed body declaring an external entity answers 400 and resolves nothing")
        void externalEntity_answers400() throws Exception {
            // Arrange: a property list whose DOCTYPE declares an entity that reads a local file
            byte[] body = ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<!DOCTYPE plist [<!ENTITY leak SYSTEM \"file:///etc/hostname\">]>\n"
                    + "<plist version=\"1.0\"><dict><key>MessageType</key><string>&leak;</string></dict></plist>")
                    .getBytes(StandardCharsets.UTF_8);

            // Act
            ResultActions response = sendSigned(identity, body);

            // Assert: refused, and the enrollment stays PENDING
            response.andExpect(status().isBadRequest());
            assertEquals(DeviceEnrollmentStatus.PENDING, reloadEnrollment().getStatus());
        }

        @Test
        @DisplayName("UserAuthenticate answers 410 DEV_STA_003")
        void userAuthenticate_answers410() throws Exception {
            // Arrange: a UserAuthenticate of the user channel, which Ulak never serves
            byte[] body = UlakMdmPlistTestData.body(UlakMdmPlistTestData.message("UserAuthenticate",
                    "UserID", UUID.randomUUID().toString()));

            // Act
            ResultActions response = sendSigned(identity, body);

            // Assert: answered as gone for good
            response.andExpect(status().isGone()).andExpect(jsonPath("$.error.code").value("DEV_STA_003"));
        }
    }

    @Nested
    @DisplayName("Promotion and the user channel")
    class Promotion {

        @Test
        @DisplayName("A TokenUpdate naming a user answers 410 DEV_STA_003 and changes nothing")
        void tokenUpdateWithUserId_isGoneAndChangesNothing() throws Exception {
            // Arrange: the Mac has presented itself, so a device TokenUpdate would promote the enrollment.
            sendSigned(identity, authenticateBody(device.getSerialNumber())).andExpect(status().isOk());

            // Act
            ResultActions response = sendSigned(identity, tokenUpdateOfUserBody());

            // Assert
            response.andExpect(status().isGone()).andExpect(jsonPath("$.error.code").value("DEV_STA_003"));
            DeviceEnrollment unchanged = reloadEnrollment();
            assertEquals(DeviceEnrollmentStatus.AUTHENTICATED, unchanged.getStatus());
            assertNull(unchanged.getPushToken());
            assertEquals(0, countActiveEnrollments());
        }

        @Test
        @DisplayName("Enrolling again replaces the ACTIVE enrollment, keeps its lock and cancels its other commands")
        void reEnrollment_replacesAndMovesOnlyLockAndErase() throws Exception {
            // Arrange
            AppleCredentialTestData.Credential olderIdentity = UlakMdmSignatureTestData.identity(DEVICE_CA);
            DeviceEnrollment older = saveActiveEnrollment(olderIdentity);
            Instant lockDeadline = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS);
            DeviceCommand lock = saveCommand(older, DeviceCommandRequestType.DEVICE_LOCK, DeviceCommandStatus.QUEUED,
                    null, lockDeadline);
            DeviceCommand erase = saveCommand(older, DeviceCommandRequestType.ERASE_DEVICE,
                    DeviceCommandStatus.NOT_NOW, Instant.now(), null);
            DeviceCommand removeProfile = saveCommand(older, DeviceCommandRequestType.REMOVE_PROFILE,
                    DeviceCommandStatus.QUEUED, null, null);
            sendSigned(identity, authenticateBody(device.getSerialNumber())).andExpect(status().isOk());

            // Act
            ResultActions response = sendSigned(identity, tokenUpdateBody());

            // Assert
            response.andExpect(status().isOk());
            DeviceEnrollment replaced = reload(older);
            assertEquals(DeviceEnrollmentStatus.INACTIVE, replaced.getStatus());
            assertEquals(DeviceDeactivationReason.REPLACED, replaced.getDeactivationReason());
            assertEquals(DeviceEnrollmentStatus.ACTIVE, reloadEnrollment().getStatus());
            assertEquals(1, countActiveEnrollments());
            DeviceCommand movedLock = reloadCommand(lock);
            assertEquals(enrollment.getId(), movedLock.getEnrollmentId());
            assertEquals(DeviceCommandStatus.QUEUED, movedLock.getStatus());
            assertEquals(lockDeadline, movedLock.getDeadlineAt().truncatedTo(ChronoUnit.MILLIS));
            assertEquals(enrollment.getId(), reloadCommand(erase).getEnrollmentId());
            DeviceCommand canceled = reloadCommand(removeProfile);
            assertEquals(older.getId(), canceled.getEnrollmentId());
            assertEquals(DeviceCommandStatus.CANCELED, canceled.getStatus());
            sendSigned(olderIdentity, tokenUpdateBody()).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("A renewal's first TokenUpdate promotes it without Authenticate; the old certificate then gets 401")
        void renewalTokenUpdate_promotesAndRefusesOldCertificate() throws Exception {
            // Arrange
            AppleCredentialTestData.Credential olderIdentity = UlakMdmSignatureTestData.identity(DEVICE_CA);
            DeviceEnrollment renewed = saveActiveEnrollment(olderIdentity);
            DeviceCommand sent = saveCommand(renewed, DeviceCommandRequestType.REMOVE_PROFILE,
                    DeviceCommandStatus.SENT, Instant.now(), null);
            AppleCredentialTestData.Credential renewalIdentity = UlakMdmSignatureTestData.identity(DEVICE_CA);
            DeviceEnrollment renewal = saveEnrollment(renewalIdentity, DeviceEnrollmentStatus.PENDING,
                    renewed.getId());

            // Act
            ResultActions response = sendSigned(renewalIdentity, tokenUpdateBody());

            // Assert
            response.andExpect(status().isOk());
            DeviceEnrollment promoted = reload(renewal);
            assertEquals(DeviceEnrollmentStatus.ACTIVE, promoted.getStatus());
            assertEquals(HexFormat.of().formatHex(PUSH_TOKEN), promoted.getPushToken());
            DeviceEnrollment ended = reload(renewed);
            assertEquals(DeviceEnrollmentStatus.INACTIVE, ended.getStatus());
            assertEquals(DeviceDeactivationReason.RENEWED, ended.getDeactivationReason());
            DeviceCommand moved = reloadCommand(sent);
            assertEquals(renewal.getId(), moved.getEnrollmentId());
            assertEquals(DeviceCommandStatus.SENT, moved.getStatus());
            assertEquals(1, countActiveEnrollments());
            sendSigned(olderIdentity, tokenUpdateBody()).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("A renewal's CheckOut promotes it with the renewed push values, then ends the management")
        void renewalCheckOut_promotesThenChecksOut() throws Exception {
            // Arrange
            AppleCredentialTestData.Credential olderIdentity = UlakMdmSignatureTestData.identity(DEVICE_CA);
            DeviceEnrollment renewed = saveActiveEnrollment(olderIdentity);
            DeviceCommand queued = saveCommand(renewed, DeviceCommandRequestType.REMOVE_PROFILE,
                    DeviceCommandStatus.QUEUED, null, null);
            AppleCredentialTestData.Credential renewalIdentity = UlakMdmSignatureTestData.identity(DEVICE_CA);
            DeviceEnrollment renewal = saveEnrollment(renewalIdentity, DeviceEnrollmentStatus.PENDING,
                    renewed.getId());

            // Act
            ResultActions response = sendSigned(renewalIdentity, checkOutBody());

            // Assert
            response.andExpect(status().isOk());
            assertEquals(DeviceDeactivationReason.RENEWED, reload(renewed).getDeactivationReason());
            DeviceEnrollment checkedOut = reload(renewal);
            assertEquals(DeviceEnrollmentStatus.INACTIVE, checkedOut.getStatus());
            assertEquals(DeviceDeactivationReason.CHECKED_OUT, checkedOut.getDeactivationReason());
            assertNotNull(checkedOut.getEnrolledAt());
            assertEquals(OLDER_PUSH_TOKEN, checkedOut.getPushToken());
            DeviceCommand canceled = reloadCommand(queued);
            assertEquals(renewal.getId(), canceled.getEnrollmentId());
            assertEquals(DeviceCommandStatus.CANCELED, canceled.getStatus());
            assertEquals(DeviceEnrollmentStatus.INACTIVE, reloadEnrollment().getStatus());
            assertEquals(DeviceDeactivationReason.VOIDED, reloadEnrollment().getDeactivationReason());
            assertEquals(DeviceStatus.UNENROLLED, deviceRepository.findById(device.getId()).orElseThrow().getStatus());
            assertEquals(0, countActiveEnrollments());
        }

        @Test
        @DisplayName("Two first TokenUpdates at once promote the enrollment once")
        void parallelFirstTokenUpdates_promoteOnce() throws Exception {
            // Arrange
            sendSigned(identity, authenticateBody(device.getSerialNumber())).andExpect(status().isOk());
            byte[] body = tokenUpdateBody();
            String signature = UlakMdmSignatureTestData.sign(identity, body);
            CountDownLatch start = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(2);
            try {
                List<Callable<Integer>> calls = new ArrayList<>();
                for (int index = 0; index < 2; index++) {
                    calls.add(() -> {
                        start.await();
                        return mockMvc.perform(checkIn(body).header(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER,
                                signature)).andReturn().getResponse().getStatus();
                    });
                }
                List<Future<Integer>> futures = new ArrayList<>();
                for (Callable<Integer> call : calls) {
                    futures.add(executor.submit(call));
                }

                // Act
                start.countDown();
                List<Integer> statuses = new ArrayList<>();
                for (Future<Integer> future : futures) {
                    statuses.add(future.get(30, TimeUnit.SECONDS));
                }

                // Assert: the second TokenUpdate waits on the device lock and finds the enrollment ACTIVE.
                assertEquals(List.of(200, 200), statuses);
                assertEquals(DeviceEnrollmentStatus.ACTIVE, reloadEnrollment().getStatus());
                assertEquals(1, countActiveEnrollments());
                Integer activations = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM dojo.audit_logs "
                        + "WHERE entity_id = ? AND action = ?", Integer.class, enrollment.getId(),
                        DeviceCheckInConstant.AUDIT_ACTION_ACTIVATED);
                assertEquals(1, activations);
            } finally {
                executor.shutdownNow();
            }
        }

        @Test
        @DisplayName("A TokenUpdate waiting on the device row while a CheckOut voids the enrollment answers 401 "
                + "and leaves it voided")
        void tokenUpdateWaitingOnCheckOut_leavesTheEnrollmentVoided() throws Exception {
            // Arrange: the Mac has presented itself, so the TokenUpdate takes the baseline lock before the row.
            sendSigned(identity, authenticateBody(device.getSerialNumber())).andExpect(status().isOk());

            // Act: a CheckOut voids the enrollment while the TokenUpdate waits on the device row.
            int tokenUpdateStatus = tokenUpdateWhileDeviceRowHeld("UPDATE shrine.device_enrollments "
                    + "SET status = 'INACTIVE', deactivation_reason = 'VOIDED', deactivated_at = now() WHERE id = ?");

            // Assert: nothing promotes after management ended, and no baseline is queued for the voided identity.
            assertEquals(401, tokenUpdateStatus);
            DeviceEnrollment voided = reloadEnrollment();
            assertEquals(DeviceEnrollmentStatus.INACTIVE, voided.getStatus());
            assertEquals(DeviceDeactivationReason.VOIDED, voided.getDeactivationReason());
            assertEquals(0, countActiveEnrollments());
            assertEquals(0, countInstallsOfEnrollment());
        }

        @Test
        @DisplayName("A first TokenUpdate waiting on the device row while another one promotes the enrollment "
                + "neither replaces it nor delivers the baseline again")
        void tokenUpdateWaitingOnParallelPromotion_keepsTheEnrollmentActive() throws Exception {
            // Arrange: the Mac has presented itself, so the TokenUpdate takes the baseline lock before the row.
            sendSigned(identity, authenticateBody(device.getSerialNumber())).andExpect(status().isOk());

            // Act: a parallel TokenUpdate promotes the enrollment while this one waits on the device row.
            int tokenUpdateStatus = tokenUpdateWhileDeviceRowHeld("UPDATE shrine.device_enrollments "
                    + "SET status = 'ACTIVE', enrolled_at = now() WHERE id = ?");

            // Assert: the waiting TokenUpdate finds the enrollment ACTIVE, so it only stores its push values.
            assertEquals(200, tokenUpdateStatus);
            DeviceEnrollment active = reloadEnrollment();
            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
            assertNull(active.getDeactivationReason());
            assertEquals(HexFormat.of().formatHex(PUSH_TOKEN), active.getPushToken());
            assertEquals(1, countActiveEnrollments());
            assertEquals(0, countInstallsOfEnrollment());
        }
    }

    /** Makes the test enrollment the Mac's ACTIVE one, as after its first TokenUpdate. */
    private void activateEnrollment() {
        enrollment.setStatus(DeviceEnrollmentStatus.ACTIVE);
        enrollment.setEnrolledAt(Instant.now());
        enrollment = deviceEnrollmentRepository.saveAndFlush(enrollment);
    }

    /** A command whose stored payload is a real encrypted Command dictionary, as the queue writes it. */
    private DeviceCommand saveDeliverableCommand(DeviceEnrollment owner, DeviceCommandStatus commandStatus,
            Instant sentAt) {
        DeviceCommand command = saveCommand(owner, DeviceCommandRequestType.DEVICE_INFORMATION, commandStatus,
                sentAt, null);
        NSDictionary payload = new NSDictionary();
        payload.put("RequestType", "DeviceInformation");
        jdbcTemplate.update("UPDATE shrine.device_commands SET payload_plist_encrypted = ? WHERE id = ?",
                aesEncryptionService.encrypt(payload.toXMLPropertyList()), command.getId());
        return command;
    }

    private static byte[] connectBody(String connectStatus, UUID commandUuid, Object... keysAndValues) {
        NSDictionary message = new NSDictionary();
        message.put("Status", connectStatus);
        message.put("UDID", UDID);
        if (commandUuid != null) {
            message.put("CommandUUID", commandUuid.toString());
        }
        // Keys and values come in pairs; an odd count is a mistake in the test, named here instead of as an index error.
        if (keysAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("Keys and values must come in pairs, got " + keysAndValues.length);
        }
        for (int index = 0; index < keysAndValues.length; index += 2) {
            message.put((String) keysAndValues[index], keysAndValues[index + 1]);
        }
        return UlakMdmPlistTestData.body(message);
    }

    private ResultActions connectSigned(AppleCredentialTestData.Credential signer, byte[] body) throws Exception {
        return mockMvc.perform(put("/ulak/mdm/{connectionId}/connect", connection.getId())
                .contentType(CHECK_IN_CONTENT_TYPE)
                .content(body)
                .header(SecurityConstant.ULAK_MDM_SIGNATURE_HEADER, UlakMdmSignatureTestData.sign(signer, body)));
    }

    private static NSDictionary readCommand(ResultActions response) throws Exception {
        return (NSDictionary) PropertyListParser.parse(response.andReturn().getResponse().getContentAsByteArray());
    }

    @Nested
    @DisplayName("Connect")
    class Connect {

        @Test
        @DisplayName("Idle hands out the queued command as a plist, and Acknowledged stores its result encrypted")
        void idleThenAcknowledged_deliversAndStoresResult() throws Exception {
            // Arrange
            activateEnrollment();
            DeviceCommand queued = saveDeliverableCommand(enrollment, DeviceCommandStatus.QUEUED, null);

            // Act
            ResultActions idle = connectSigned(identity, connectBody("Idle", null));

            // Assert
            idle.andExpect(status().isOk());
            NSDictionary delivered = readCommand(idle);
            assertEquals(queued.getCommandUuid().toString(), delivered.objectForKey("CommandUUID").toJavaObject());
            assertEquals("DeviceInformation",
                    ((NSDictionary) delivered.objectForKey("Command")).objectForKey("RequestType").toJavaObject());
            assertEquals(DeviceCommandStatus.SENT, reloadCommand(queued).getStatus());

            // Act
            NSDictionary queryResponses = new NSDictionary();
            queryResponses.put("SerialNumber", device.getSerialNumber());
            queryResponses.put("Model", "Mac15,3");
            queryResponses.put("OSVersion", "26.1");
            queryResponses.put("BuildVersion", "25B78");
            byte[] acknowledged = connectBody("Acknowledged", queued.getCommandUuid(), "QueryResponses",
                    queryResponses);
            ResultActions report = connectSigned(identity, acknowledged);

            // Assert
            report.andExpect(status().isOk()).andExpect(content().bytes(new byte[0]));
            DeviceCommand answered = reloadCommand(queued);
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, answered.getStatus());
            assertNotNull(answered.getCompletedAt());
            assertEquals(new String(acknowledged, StandardCharsets.UTF_8),
                    aesEncryptionService.decrypt(answered.getResultPlistEncrypted()));
            // The answer is stored as the device's details and inventory in the same request.
            Device reported = deviceRepository.findById(device.getId()).orElseThrow();
            assertEquals("Mac15,3", reported.getModel());
            assertEquals("26.1", reported.getOsVersion());
            assertEquals("25B78", reported.getOsBuild());
            assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shrine.device_inventory WHERE device_id = ? "
                    + "AND kind = 'DEVICE_INFORMATION' AND collected_at IS NOT NULL", Integer.class, device.getId()));
        }

        @Test
        @DisplayName("A ProfileList lacking a baseline profile queues its install, which the Mac gets right away")
        void profileListLackingABaselineProfile_installsItInTheSameSession() throws Exception {
            // Arrange: the Mac lists every baseline profile except the FileVault one.
            activateEnrollment();
            DeviceCommand sent = saveCommand(enrollment, DeviceCommandRequestType.PROFILE_LIST,
                    DeviceCommandStatus.SENT, Instant.now(), null);
            NSArray listedProfiles = new NSArray(3);
            List<String> installed = List.of(DeviceConstant.BASELINE_FIREWALL_PROFILE_IDENTIFIER,
                    DeviceConstant.BASELINE_PASSCODE_PROFILE_IDENTIFIER,
                    DeviceConstant.BASELINE_FILEVAULT_ESCROW_PROFILE_IDENTIFIER);
            for (int index = 0; index < installed.size(); index++) {
                NSDictionary listedProfile = new NSDictionary();
                listedProfile.put("PayloadIdentifier", installed.get(index));
                listedProfiles.setValue(index, listedProfile);
            }

            // Act
            ResultActions report = connectSigned(identity, connectBody("Acknowledged", sent.getCommandUuid(),
                    "ProfileList", listedProfiles));

            // Assert: the install is handed out in the answer, so no push is needed.
            report.andExpect(status().isOk());
            assertEquals("InstallProfile",
                    ((NSDictionary) readCommand(report).objectForKey("Command")).objectForKey("RequestType")
                            .toJavaObject());
            List<String> installs = jdbcTemplate.queryForList("SELECT profile_identifier FROM shrine.device_commands "
                    + "WHERE enrollment_id = ? AND request_type = 'INSTALL_PROFILE'", String.class, enrollment.getId());
            assertEquals(List.of(DeviceConstant.BASELINE_FILEVAULT_PROFILE_IDENTIFIER), installs);

            // Act: the Mac reports the same list again before it ran the install.
            DeviceCommand sentAgain = saveCommand(enrollment, DeviceCommandRequestType.PROFILE_LIST,
                    DeviceCommandStatus.SENT, Instant.now(), null);
            connectSigned(identity, connectBody("Acknowledged", sentAgain.getCommandUuid(), "ProfileList",
                    listedProfiles)).andExpect(status().isOk());

            // Assert: the open install is not queued twice.
            assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shrine.device_commands "
                    + "WHERE enrollment_id = ? AND request_type = 'INSTALL_PROFILE'", Integer.class,
                    enrollment.getId()));
        }

        @Test
        @DisplayName("An acknowledged SecurityInfo stores the allowlisted state and never the recovery key")
        void acknowledgedSecurityInfo_storesAllowlistedState() throws Exception {
            // Arrange
            activateEnrollment();
            DeviceCommand sent = saveCommand(enrollment, DeviceCommandRequestType.SECURITY_INFO,
                    DeviceCommandStatus.SENT, Instant.now(), null);
            NSDictionary firewall = new NSDictionary();
            firewall.put("FirewallEnabled", true);
            NSDictionary securityInfo = new NSDictionary();
            securityInfo.put("FDE_Enabled", false);
            securityInfo.put("SystemIntegrityProtectionEnabled", true);
            securityInfo.put("FirewallSettings", firewall);
            securityInfo.put("RemoteDesktopEnabled", false);

            // Act
            ResultActions report = connectSigned(identity, connectBody("Acknowledged", sent.getCommandUuid(),
                    "SecurityInfo", securityInfo));

            // Assert
            report.andExpect(status().isOk());
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, reloadCommand(sent).getStatus());
            String stored = jdbcTemplate.queryForObject("SELECT data::text FROM shrine.device_inventory "
                    + "WHERE device_id = ? AND kind = 'SECURITY_INFO'", String.class, device.getId());
            assertTrue(stored.contains("\"FirewallSettings.FirewallEnabled\": true"));
            assertTrue(stored.contains("\"SystemIntegrityProtectionEnabled\": true"));
            assertTrue(stored.contains("\"FDE_Enabled\": false"));
            assertFalse(stored.contains("RemoteDesktopEnabled"));
        }

        @Test
        @DisplayName("An acknowledged InstalledApplicationList replaces the device's installed apps")
        void acknowledgedInstalledApplicationList_replacesApps() throws Exception {
            // Arrange
            activateEnrollment();
            jdbcTemplate.update("INSERT INTO shrine.device_installed_apps (organization_id, device_id, name, "
                    + "collected_at) VALUES (?, ?, 'Removed App', now())", device.getOrganizationId(), device.getId());
            DeviceCommand sent = saveCommand(enrollment, DeviceCommandRequestType.INSTALLED_APPLICATION_LIST,
                    DeviceCommandStatus.SENT, Instant.now(), null);
            NSDictionary safari = new NSDictionary();
            safari.put("Identifier", "com.apple.Safari");
            safari.put("Name", "Safari");
            safari.put("ShortVersion", "18.2");
            NSDictionary helper = new NSDictionary();
            helper.put("Name", "Legacy Helper");
            helper.put("Version", "7");

            // Act
            ResultActions report = connectSigned(identity, connectBody("Acknowledged", sent.getCommandUuid(),
                    "InstalledApplicationList", new NSArray(safari, helper)));

            // Assert
            report.andExpect(status().isOk());
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, reloadCommand(sent).getStatus());
            List<String> storedApps = jdbcTemplate.queryForList("SELECT concat_ws('|', bundle_id, name, version) "
                    + "FROM shrine.device_installed_apps WHERE device_id = ? ORDER BY name", String.class,
                    device.getId());
            assertEquals(List.of("Legacy Helper|7", "com.apple.Safari|Safari|18.2"), storedApps);
        }

        @Test
        @DisplayName("NotNow keeps the command open without handing it back, and the next Idle offers it again")
        void notNowThenIdle_offersCommandAgain() throws Exception {
            // Arrange
            activateEnrollment();
            DeviceCommand sent = saveDeliverableCommand(enrollment, DeviceCommandStatus.SENT, Instant.now());

            // Act
            ResultActions declined = connectSigned(identity, connectBody("NotNow", sent.getCommandUuid()));

            // Assert
            declined.andExpect(status().isOk()).andExpect(content().bytes(new byte[0]));
            assertEquals(DeviceCommandStatus.NOT_NOW, reloadCommand(sent).getStatus());

            // Act
            ResultActions idle = connectSigned(identity, connectBody("Idle", null));

            // Assert
            idle.andExpect(status().isOk());
            assertEquals(sent.getCommandUuid().toString(), readCommand(idle).objectForKey("CommandUUID").toJavaObject());
            assertEquals(DeviceCommandStatus.SENT, reloadCommand(sent).getStatus());
        }

        @Test
        @DisplayName("An unreadable stored payload ends its command, the next one is handed out and the report is kept")
        void unreadablePayload_endsCommandAndHandsOutNext() throws Exception {
            // Arrange
            activateEnrollment();
            DeviceCommand reported = saveDeliverableCommand(enrollment, DeviceCommandStatus.SENT, Instant.now());
            DeviceCommand broken = saveCommand(enrollment, DeviceCommandRequestType.DEVICE_LOCK,
                    DeviceCommandStatus.QUEUED, null, null);
            jdbcTemplate.update("UPDATE shrine.device_commands SET payload_plist_encrypted = ? WHERE id = ?",
                    aesEncryptionService.encrypt("not a property list"), broken.getId());
            DeviceCommand next = saveDeliverableCommand(enrollment, DeviceCommandStatus.QUEUED, null);

            // Act
            ResultActions response = connectSigned(identity, connectBody("Acknowledged", reported.getCommandUuid(),
                    "QueryResponses", new NSDictionary()));

            // Assert
            response.andExpect(status().isOk());
            assertEquals(next.getCommandUuid().toString(),
                    readCommand(response).objectForKey("CommandUUID").toJavaObject());
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, reloadCommand(reported).getStatus());
            DeviceCommand ended = reloadCommand(broken);
            assertEquals(DeviceCommandStatus.COMMAND_FORMAT_ERROR, ended.getStatus());
            assertNotNull(ended.getCompletedAt());
            assertEquals(DeviceCommandStatus.SENT, reloadCommand(next).getStatus());
        }

        @Test
        @DisplayName("A report on an unknown command or one of another enrollment answers 401 and changes nothing")
        void unknownOrForeignCommand_isRefused() throws Exception {
            // Arrange
            activateEnrollment();
            DeviceEnrollment ended = saveEnrollment(UlakMdmSignatureTestData.identity(DEVICE_CA),
                    DeviceEnrollmentStatus.PENDING, null);
            ended.setStatus(DeviceEnrollmentStatus.INACTIVE);
            ended.setDeactivationReason(DeviceDeactivationReason.VOIDED);
            ended.setDeactivatedAt(Instant.now());
            ended = deviceEnrollmentRepository.saveAndFlush(ended);
            DeviceCommand foreign = saveDeliverableCommand(ended, DeviceCommandStatus.SENT, Instant.now());

            // Act and Assert
            connectSigned(identity, connectBody("Acknowledged", UUID.randomUUID())).andExpect(status().isUnauthorized());
            connectSigned(identity, connectBody("Acknowledged", foreign.getCommandUuid()))
                    .andExpect(status().isUnauthorized());
            assertEquals(DeviceCommandStatus.SENT, reloadCommand(foreign).getStatus());
            assertNull(reloadCommand(foreign).getResultPlistEncrypted());
        }

        @Test
        @DisplayName("A renewal's first connect promotes it and records the report on a command it took over")
        void renewalConnect_promotesAndRecordsReport() throws Exception {
            // Arrange
            activateEnrollment();
            DeviceCommand sent = saveDeliverableCommand(enrollment, DeviceCommandStatus.SENT, Instant.now());
            AppleCredentialTestData.Credential renewalIdentity = UlakMdmSignatureTestData.identity(DEVICE_CA);
            DeviceEnrollment renewal = saveEnrollment(renewalIdentity, DeviceEnrollmentStatus.PENDING,
                    enrollment.getId());

            // Act
            ResultActions response = connectSigned(renewalIdentity,
                    connectBody("Acknowledged", sent.getCommandUuid()));

            // Assert
            response.andExpect(status().isOk());
            assertEquals(DeviceEnrollmentStatus.ACTIVE, reload(renewal).getStatus());
            assertEquals(DeviceDeactivationReason.RENEWED, reloadEnrollment().getDeactivationReason());
            DeviceCommand answered = reloadCommand(sent);
            assertEquals(renewal.getId(), answered.getEnrollmentId());
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, answered.getStatus());
            connectSigned(identity, connectBody("Idle", null)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("A connect body above the 1 MiB check-in limit is accepted on the connect path")
        void largeResult_isAccepted() throws Exception {
            // Arrange
            activateEnrollment();
            String padding = "a".repeat(SecurityConstant.ULAK_MDM_CHECKIN_MAX_BODY_BYTES + 1);

            // Act and Assert
            connectSigned(identity, connectBody("Idle", null, "Padding", padding)).andExpect(status().isOk());
        }
    }
}
