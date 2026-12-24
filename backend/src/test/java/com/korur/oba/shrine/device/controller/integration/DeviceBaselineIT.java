package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Purpose:
 * Reads and replaces the device baseline through the API against the Flyway-migrated schema: who may read and
 * change it, the bounds, the version a change is based on, the row, audit row and OWNER emails a change writes,
 * and the commands it queues on the organization's managed Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class DeviceBaselineIT extends ObaIntegrationTest {

    private static final String BASELINES = "SELECT count(*) FROM shrine.device_baselines WHERE organization_id = ?";
    private static final String BASELINE_AUDITS = "SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ? "
            + "AND action = 'DEVICE_BASELINE_CHANGED'";
    private static final String OWNER_EMAILS = "SELECT count(*) FROM shrine.outbox_events "
            + "WHERE event_type = 'ULAK_DEVICE_OWNER_EMAIL' AND payload LIKE ?";

    private static final Instant TEN_YEARS_ON = Instant.now().plus(3650, ChronoUnit.DAYS);
    private static final Credential PROFILE_SIGNER = AppleCredentialTestData.rsa("Ulak Profile Signing",
            TEN_YEARS_ON);
    private static final Credential ESCROW = AppleCredentialTestData.rsa("Ulak FileVault Escrow", TEN_YEARS_ON);
    private static final String INSTALLS_OF_DEVICE = "SELECT count(*) FROM shrine.device_commands "
            + "WHERE device_id = ? AND request_type = 'INSTALL_PROFILE'";
    private static final String QUEUED_INSTALLS_OF_PROFILE = "SELECT count(*) FROM shrine.device_commands "
            + "WHERE device_id = ? AND request_type = 'INSTALL_PROFILE' AND profile_identifier = ? "
            + "AND status = 'QUEUED'";
    private static final String CANCELED_INSTALLS_OF_PROFILE = "SELECT count(*) FROM shrine.device_commands "
            + "WHERE device_id = ? AND request_type = 'INSTALL_PROFILE' AND profile_identifier = ? "
            + "AND status = 'CANCELED'";
    private static final String PUSHES = "SELECT count(*) FROM shrine.outbox_events "
            + "WHERE event_type = 'ULAK_DEVICE_PUSH' AND payload LIKE ?";
    private static final String FIREWALL_PROFILE = "com.korur.ulak.baseline.firewall";
    private static final String PASSCODE_PROFILE = "com.korur.ulak.baseline.passcode";

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private AESEncryptionService aesEncryptionService;

    private Organization organization;
    private String domain;
    private User owner;
    private User admin;
    private User member;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        grantEveryAppToEveryone(organization);
        domain = uniqueDomain();
        owner = createActiveMember(organization, domain, OrganizationMemberRole.OWNER).getUser();
        admin = createActiveMember(organization, domain, OrganizationMemberRole.ADMIN).getUser();
        member = createActiveMember(organization, domain, OrganizationMemberRole.MEMBER).getUser();
    }

    private ResultActions getBaseline(User user) throws Exception {
        return mockMvc.perform(get("/device-baseline")
                .with(jwtOf(user))
                .header(CommonConstant.HEADER_ORGANIZATION_ID, organization.getId()));
    }

    private ResultActions putBaseline(User user, String body) throws Exception {
        return mockMvc.perform(put("/device-baseline")
                .with(jwtOf(user))
                .header(CommonConstant.HEADER_ORGANIZATION_ID, organization.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    // A change based on the defaults, version 0.
    private static String aBody(int screenLockSeconds, int updateDeadlineDays) {
        return aBody(screenLockSeconds, updateDeadlineDays, 0L);
    }

    private static String aBody(int screenLockSeconds, int updateDeadlineDays, long version) {
        return "{\"fileVaultRequired\":true,\"firewallEnabled\":true,\"screenLockSeconds\":" + screenLockSeconds
                + ",\"minimumPasswordLength\":12,\"updateDeadlineDays\":" + updateDeadlineDays
                + ",\"minimumMacosVersion\":\"14.0\",\"version\":" + version + "}";
    }

    // The email of a baseline change to the given address, as the outbox stores it.
    private String anEmailTo(User recipient) {
        return "%DEVICE_BASELINE_CHANGED%" + recipient.getEmail() + "%";
    }

    @Nested
    @DisplayName("GET /device-baseline")
    class GetBaseline {

        @Test
        @DisplayName("An ADMIN reads the defaults of an organization without a baseline, and no row is written")
        void admin_readsTheDefaults() throws Exception {
            // Act and Assert: the defaults, with no editor and no change time.
            getBaseline(admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.screenLockSeconds").value(300))
                    .andExpect(jsonPath("$.data.updateDeadlineDays").value(14))
                    .andExpect(jsonPath("$.data.updatedAt").doesNotExist())
                    .andExpect(jsonPath("$.data.updatedById").doesNotExist())
                    .andExpect(jsonPath("$.data.updatedByFirstName").doesNotExist())
                    .andExpect(jsonPath("$.data.version").value(0));
            // Assert: reading stored no baseline for the organization.
            assertEquals(0L, count(BASELINES, organization.getId()));
        }

        @Test
        @DisplayName("An OWNER reads the baseline too")
        void owner_readsTheBaseline() throws Exception {
            // Act and Assert: the OWNER reads the baseline.
            getBaseline(owner).andExpect(status().isOk());
        }

        @Test
        @DisplayName("A MEMBER is refused with 403")
        void member_isRefused() throws Exception {
            // Act and Assert: the MEMBER is refused.
            getBaseline(member).andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("PUT /device-baseline")
    class UpdateBaseline {

        @Test
        @DisplayName("An OWNER's change stores the organization's row at version 1, writes one audit row and "
                + "emails the OWNER once")
        void owner_changesTheBaselineWithTrail() throws Exception {
            // Act and Assert: the new baseline comes back with the OWNER as its editor and a change time.
            putBaseline(owner, aBody(600, 7))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.screenLockSeconds").value(600))
                    .andExpect(jsonPath("$.data.updateDeadlineDays").value(7))
                    .andExpect(jsonPath("$.data.updatedById").value(owner.getId().toString()))
                    .andExpect(jsonPath("$.data.updatedAt").exists())
                    .andExpect(jsonPath("$.data.version").value(1));

            // Assert: one row, one audit row and one email to the organization's only OWNER.
            assertEquals(1L, count(BASELINES + " AND screen_lock_seconds = 600 AND updated_by_user_id = ?",
                    organization.getId(), owner.getId()));
            assertEquals(1L, count(BASELINE_AUDITS, organization.getId()));
            assertEquals(1L, count(OWNER_EMAILS, anEmailTo(owner)));
            // The ADMIN is not an OWNER and gets no email.
            assertEquals(0L, count(OWNER_EMAILS, anEmailTo(admin)));
        }

        @Test
        @DisplayName("A second change based on version 1 updates the same row to version 2 and writes a second audit "
                + "row")
        void secondChange_updatesTheSameRow() throws Exception {
            // Arrange: a first change.
            putBaseline(owner, aBody(600, 7)).andExpect(status().isOk());

            // Act: a second change, based on the stored version.
            putBaseline(owner, aBody(900, 7, 1L))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.version").value(2));

            // Assert: still one row, now with the second value, and two audit rows.
            assertEquals(1L, count(BASELINES, organization.getId()));
            assertEquals(1L, count(BASELINES + " AND screen_lock_seconds = 900", organization.getId()));
            assertEquals(2L, count(BASELINE_AUDITS, organization.getId()));
        }

        @Test
        @DisplayName("A request equal to the defaults writes no row, no audit row and no email")
        void unchangedRequest_writesNothing() throws Exception {
            // Act and Assert: the defaults come back, still without an editor.
            putBaseline(owner, aBody(300, 14))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.updatedById").doesNotExist());
            assertEquals(0L, count(BASELINES, organization.getId()));
            assertEquals(0L, count(BASELINE_AUDITS, organization.getId()));
            assertEquals(0L, count(OWNER_EMAILS, anEmailTo(owner)));
        }

        @Test
        @DisplayName("A first change based on the defaults after another OWNER stored the row answers 409")
        void changeFromTheDefaults_afterAnotherOwnerStoredTheRow_isRefused() throws Exception {
            // Arrange: a second OWNER stores the first row while the first OWNER still has the defaults open.
            User secondOwner = createActiveMember(organization, domain, OrganizationMemberRole.OWNER).getUser();
            putBaseline(secondOwner, aBody(600, 7)).andExpect(status().isOk());

            // Act and Assert: the change based on the defaults is refused instead of overwriting the stored row.
            putBaseline(owner, aBody(900, 14))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_005"));
            assertEquals(1L, count(BASELINES + " AND screen_lock_seconds = 600", organization.getId()));
            assertEquals(1L, count(BASELINE_AUDITS, organization.getId()));
        }

        @Test
        @DisplayName("A change based on an older version than the stored row answers 409 and stores nothing")
        void staleVersion_isRefused() throws Exception {
            // Arrange: two changes raise the row to version 2.
            putBaseline(owner, aBody(600, 7)).andExpect(status().isOk());
            putBaseline(owner, aBody(900, 7, 1L)).andExpect(status().isOk());

            // Act and Assert: a change based on version 1 is refused and the row keeps the second value.
            putBaseline(owner, aBody(1200, 7, 1L))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_005"));
            assertEquals(1L, count(BASELINES + " AND screen_lock_seconds = 900", organization.getId()));
            assertEquals(2L, count(BASELINE_AUDITS, organization.getId()));
        }

        @Test
        @DisplayName("An ADMIN is refused with 403 and nothing is stored")
        void admin_isRefused() throws Exception {
            // Act and Assert
            putBaseline(admin, aBody(600, 7)).andExpect(status().isForbidden());
            assertEquals(0L, count(BASELINES, organization.getId()));
        }

        @Test
        @DisplayName("A MEMBER is refused with 403 and nothing is stored")
        void member_isRefused() throws Exception {
            // Act and Assert
            putBaseline(member, aBody(600, 7)).andExpect(status().isForbidden());
            assertEquals(0L, count(BASELINES, organization.getId()));
        }

        @Test
        @DisplayName("A screen lock outside its bounds answers 422 and nothing is stored or audited")
        void valueOutOfBounds_isRefused() throws Exception {
            // Act and Assert
            putBaseline(owner, aBody(59, 7)).andExpect(status().isUnprocessableEntity());
            assertEquals(0L, count(BASELINES, organization.getId()));
            assertEquals(0L, count(BASELINE_AUDITS, organization.getId()));
        }
    }

    @Nested
    @DisplayName("Delivering a change to the Macs")
    class DeliverToMacs {

        private Device managedMac;
        private Device secondManagedMac;
        private Device retiredMac;
        private DeviceEnrollment managedEnrollment;
        private DeviceEnrollment secondManagedEnrollment;
        private DeviceEnrollment inactiveEnrollment;

        @BeforeEach
        void setUpMacs() {
            // The organization's Apple connection holds a real profile signer and escrow certificate, made here.
            appleConnectionRepository.saveAndFlush(AppleConnection.builder()
                    .organizationId(organization.getId())
                    .deviceCaCertificate("device-ca-certificate")
                    .deviceCaKeyEncrypted("device-ca-key")
                    .deviceCaNotAfter(TEN_YEARS_ON)
                    .profileSigningCertificate(PROFILE_SIGNER.certificatePem())
                    .profileSigningKeyEncrypted(aesEncryptionService.encrypt(PROFILE_SIGNER.pkcs8KeyPem()))
                    .profileSigningNotAfter(TEN_YEARS_ON)
                    .filevaultEscrowCertificate(ESCROW.certificatePem())
                    .filevaultEscrowKeyEncrypted(aesEncryptionService.encrypt(ESCROW.pkcs8KeyPem()))
                    .filevaultEscrowNotAfter(TEN_YEARS_ON)
                    .abmCertificate("abm-certificate")
                    .abmKeyEncrypted("abm-key")
                    .abmNotAfter(TEN_YEARS_ON)
                    .build());
            managedMac = aMac();
            secondManagedMac = aMac();
            retiredMac = aMac();
            managedEnrollment = anEnrollment(managedMac, DeviceEnrollmentStatus.ACTIVE);
            secondManagedEnrollment = anEnrollment(secondManagedMac, DeviceEnrollmentStatus.ACTIVE);
            inactiveEnrollment = anEnrollment(retiredMac, DeviceEnrollmentStatus.INACTIVE);
        }

        private Device aMac() {
            return deviceRepository.saveAndFlush(Device.builder()
                    .organizationId(organization.getId())
                    .serialNumber("C02" + uniqueSuffix().toUpperCase())
                    .build());
        }

        // An INACTIVE enrollment carries its deactivation, as device_enrollments_inactive_ck requires.
        private DeviceEnrollment anEnrollment(Device mac, DeviceEnrollmentStatus status) {
            DeviceEnrollment.DeviceEnrollmentBuilder<?, ?> enrollment = DeviceEnrollment.builder()
                    .organizationId(organization.getId())
                    .deviceId(mac.getId())
                    .status(status)
                    .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                            + UUID.randomUUID().toString().replace("-", ""))
                    .identityCertificateNotAfter(TEN_YEARS_ON)
                    .attestedSerialNumber(mac.getSerialNumber())
                    .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                    .enrolledAt(Instant.now());
            if (status == DeviceEnrollmentStatus.INACTIVE) {
                enrollment.deactivatedAt(Instant.now()).deactivationReason(DeviceDeactivationReason.REPLACED);
            }
            return deviceEnrollmentRepository.saveAndFlush(enrollment.build());
        }

        @Test
        @DisplayName("A change queues one install per baseline profile on every ACTIVE Mac and none on a retired one")
        void change_queuesOneInstallPerProfilePerActiveMac() throws Exception {
            // Act
            putBaseline(owner, aBody(600, 7)).andExpect(status().isOk());

            // Assert: each managed Mac waits for all four profiles, stored for the first time; the retired Mac gets
            // no command at all.
            for (Device mac : new Device[] {managedMac, secondManagedMac}) {
                assertEquals(1L, count(QUEUED_INSTALLS_OF_PROFILE, mac.getId(), FIREWALL_PROFILE));
                assertEquals(1L, count(QUEUED_INSTALLS_OF_PROFILE, mac.getId(), PASSCODE_PROFILE));
                assertEquals(4L, count(INSTALLS_OF_DEVICE, mac.getId()));
            }
            assertEquals(0L, count("SELECT count(*) FROM shrine.device_commands WHERE device_id = ?",
                    retiredMac.getId()));
        }

        @Test
        @DisplayName("A change creates exactly one push per ACTIVE enrollment, however many commands it queued")
        void change_createsOnePushPerActiveEnrollment() throws Exception {
            // Act: the first change stores every profile, so each Mac gets more than one command.
            putBaseline(owner, aBody(600, 7)).andExpect(status().isOk());

            // Assert: each ACTIVE enrollment is pushed once; the INACTIVE one is not pushed.
            assertEquals(1L, count(PUSHES, "%" + managedEnrollment.getId() + "%"));
            assertEquals(1L, count(PUSHES, "%" + secondManagedEnrollment.getId() + "%"));
            assertEquals(0L, count(PUSHES, "%" + inactiveEnrollment.getId() + "%"));
        }

        @Test
        @DisplayName("A request equal to the baseline in force queues nothing on any Mac")
        void unchangedRequest_queuesNothing() throws Exception {
            // Act: the OWNER repeats the defaults.
            putBaseline(owner, aBody(300, 14)).andExpect(status().isOk());

            // Assert
            assertEquals(0L, count("SELECT count(*) FROM shrine.device_commands WHERE organization_id = ?",
                    organization.getId()));
        }

        @Test
        @DisplayName("A second change cancels the waiting install it supersedes and leaves one queued per profile")
        void secondChange_replacesTheWaitingInstall() throws Exception {
            // Arrange: a first change queues every profile.
            putBaseline(owner, aBody(600, 7)).andExpect(status().isOk());

            // Act: a second change, based on the stored version 1, alters only the screen lock.
            putBaseline(owner, aBody(900, 7, 1L)).andExpect(status().isOk());

            // Assert: the passcode install was replaced, the unchanged firewall install stays as it was.
            assertEquals(1L, count(QUEUED_INSTALLS_OF_PROFILE, managedMac.getId(), PASSCODE_PROFILE));
            assertEquals(1L, count(CANCELED_INSTALLS_OF_PROFILE, managedMac.getId(), PASSCODE_PROFILE));
            assertEquals(1L, count(QUEUED_INSTALLS_OF_PROFILE, managedMac.getId(), FIREWALL_PROFILE));
            assertEquals(0L, count(CANCELED_INSTALLS_OF_PROFILE, managedMac.getId(), FIREWALL_PROFILE));
        }
    }
}
