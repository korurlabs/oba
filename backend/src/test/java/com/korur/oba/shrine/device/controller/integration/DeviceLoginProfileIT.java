package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceLoginProfile;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs the login profile endpoint against the Flyway-migrated PostgreSQL schema, with the access interceptor.
 *
 * Bigger picture:
 * Proves on the real schema that only an administrator of the Mac's own organization makes it due again, that a
 * refusal leaves the row and the audit log as they were, and that every renewal leaves one audit row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@DisplayName("Renewing the login profile of a Mac")
class DeviceLoginProfileIT extends AbstractTenantIT {

    private static final String AUDIT_ROWS = "SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ?::uuid "
            + "AND action = ? AND entity_id = ?::uuid";
    private static final String AUDIT_ACTION = "DEVICE_LOGIN_PROFILE_RENEWED";
    private static final String ERROR_CODE = "$.error.code";
    private static final String DEVICE_NOT_FOUND = "DEV_NOT_001";
    private static final String DEVICE_NOT_ENROLLED = "DEV_STA_001";
    private static final String SETTINGS_NOT_FOUND = "DEV_NOT_007";
    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final String TEAM_ID = "TEAMID0000";
    private static final String SERIAL_PREFIX = "C02";
    private static final Instant CERTIFICATE_NOT_AFTER = Instant.parse("2027-12-20T00:00:00Z");
    private static final Instant ENROLLED_AT = Instant.parse("2026-12-20T08:00:00Z");
    private static final Instant DEACTIVATED_AT = Instant.parse("2026-12-21T08:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private DeviceLoginSettingsRepository deviceLoginSettingsRepository;

    @Autowired
    private DeviceLoginProfileRepository deviceLoginProfileRepository;

    private static String pathOf(Device device) {
        return "/devices/" + device.getId() + "/login-profile/renew";
    }

    /** An enrolled Mac of an organization, with or without login settings, that was asked for a moment ago. */
    private Device aMac(Tenant tenant, boolean withSettings, DeviceEnrollmentStatus enrollmentStatus) {
        UUID organizationId = tenant.organization().getId();
        if (withSettings) {
            deviceLoginSettingsRepository.saveAndFlush(DeviceLoginSettings.builder().organizationId(organizationId)
                    .issuer(ISSUER).teamId(TEAM_ID).build());
        }
        Device device = deviceRepository.saveAndFlush(Device.builder().organizationId(organizationId)
                .serialNumber(SERIAL_PREFIX + uniqueSuffix().toUpperCase())
                .status(DeviceStatus.ENROLLED).build());
        DeviceEnrollment.DeviceEnrollmentBuilder<?, ?> enrollment = DeviceEnrollment.builder()
                .organizationId(organizationId)
                .deviceId(device.getId())
                .status(enrollmentStatus)
                .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .identityCertificateNotAfter(CERTIFICATE_NOT_AFTER)
                .attestedSerialNumber(device.getSerialNumber())
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .enrolledAt(ENROLLED_AT);
        // An INACTIVE enrollment carries its deactivation, as device_enrollments_inactive_ck requires.
        if (enrollmentStatus == DeviceEnrollmentStatus.INACTIVE) {
            enrollment.deactivatedAt(DEACTIVATED_AT).deactivationReason(DeviceDeactivationReason.REPLACED);
        }
        deviceEnrollmentRepository.saveAndFlush(enrollment.build());
        deviceLoginProfileRepository.saveAndFlush(DeviceLoginProfile.builder().organizationId(organizationId)
                .deviceId(device.getId()).requestedAt(Instant.now()).build());
        return device;
    }

    private Instant requestedAt(Tenant tenant, Device device) {
        return deviceLoginProfileRepository
                .findByDeviceIdAndOrganizationId(device.getId(), tenant.organization().getId()).orElseThrow()
                .getRequestedAt();
    }

    private long auditRows(Tenant tenant, Device device) {
        return count(AUDIT_ROWS, tenant.id(), AUDIT_ACTION, device.getId());
    }

    @Nested
    @DisplayName("POST /devices/{deviceId}/login-profile/renew")
    class RenewLoginProfile {

        @Test
        @DisplayName("An admin makes the Mac due again")
        void admin_makesTheMacDue() throws Exception {
            // Arrange: an enrolled Mac that was claimed a moment ago.
            Tenant tenant = newTenant();
            Device device = aMac(tenant, true, DeviceEnrollmentStatus.ACTIVE);

            // Act: an admin renews the profile.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.post(pathOf(device)), jwtOf(tenant.admin().getUser()),
                            null))
                    .andExpect(status().isAccepted());

            // Assert: no earlier claim holds the next profile back.
            assertNull(requestedAt(tenant, device));
        }

        @Test
        @DisplayName("A renewal leaves one audit row")
        void renewal_isAudited() throws Exception {
            // Arrange: an enrolled Mac that was claimed a moment ago.
            Tenant tenant = newTenant();
            Device device = aMac(tenant, true, DeviceEnrollmentStatus.ACTIVE);

            // Act: an admin renews the profile.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.post(pathOf(device)), jwtOf(tenant.admin().getUser()),
                            null))
                    .andExpect(status().isAccepted());

            // Assert: the renewal is audited once.
            assertEquals(1L, auditRows(tenant, device));
        }

        @Test
        @DisplayName("A MEMBER gets 403 and nothing changes")
        void member_isForbidden() throws Exception {
            // Arrange: an enrolled Mac that was claimed a moment ago.
            Tenant tenant = newTenant();
            Device device = aMac(tenant, true, DeviceEnrollmentStatus.ACTIVE);

            // Act: a member asks.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.post(pathOf(device)), jwtOf(tenant.member().getUser()),
                            null))
                    .andExpect(status().isForbidden());

            // Assert: the claim and the audit log are as they were.
            assertNotNull(requestedAt(tenant, device));
            assertEquals(0L, auditRows(tenant, device));
        }

        @Test
        @DisplayName("An admin of another organization gets 404 DEV_NOT_001 and nothing changes")
        void adminOfAnotherOrganization_getsNotFound() throws Exception {
            // Arrange: a Mac of one organization and an admin of another.
            Tenant tenant = newTenant();
            Tenant other = newTenant();
            Device device = aMac(tenant, true, DeviceEnrollmentStatus.ACTIVE);

            // Act: the other admin asks for the first organization's Mac.
            mockMvc.perform(in(other, MockMvcRequestBuilders.post(pathOf(device)), jwtOf(other.admin().getUser()),
                            null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath(ERROR_CODE).value(DEVICE_NOT_FOUND));

            // Assert: the claim is as it was.
            assertNotNull(requestedAt(tenant, device));
        }

        @Test
        @DisplayName("A Mac without an active enrollment answers 409 DEV_STA_001 and nothing changes")
        void unenrolledMac_getsConflict() throws Exception {
            // Arrange: a Mac whose enrollment ended.
            Tenant tenant = newTenant();
            Device device = aMac(tenant, true, DeviceEnrollmentStatus.INACTIVE);

            // Act: an admin asks.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.post(pathOf(device)), jwtOf(tenant.admin().getUser()),
                            null))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath(ERROR_CODE).value(DEVICE_NOT_ENROLLED));

            // Assert: the claim and the audit log are as they were.
            assertNotNull(requestedAt(tenant, device));
            assertEquals(0L, auditRows(tenant, device));
        }

        @Test
        @DisplayName("An organization without login settings answers 404 DEV_NOT_007 and nothing changes")
        void organizationWithoutSettings_getsNotFound() throws Exception {
            // Arrange: an enrolled Mac of an organization without login settings.
            Tenant tenant = newTenant();
            Device device = aMac(tenant, false, DeviceEnrollmentStatus.ACTIVE);

            // Act: an admin asks.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.post(pathOf(device)), jwtOf(tenant.admin().getUser()),
                            null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath(ERROR_CODE).value(SETTINGS_NOT_FOUND));

            // Assert: the claim and the audit log are as they were.
            assertNotNull(requestedAt(tenant, device));
            assertEquals(0L, auditRows(tenant, device));
        }
    }
}
