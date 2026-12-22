package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Retires a Mac through the API against the Flyway-migrated schema: the queued removal, its push, the
 * ended owner link, its audit row and the refusals that write nothing.
 */
class DeviceRetireIT extends ObaIntegrationTest {

    private static final String RETIREMENTS_OF_DEVICE = "SELECT count(*) FROM shrine.device_commands "
            + "WHERE device_id = ? AND request_type::text = 'REMOVE_PROFILE'";
    private static final String AUDITS_OF_DEVICE = "SELECT count(*) FROM dojo.audit_logs WHERE entity_id = ? "
            + "AND action = 'DEVICE_RETIRED'";
    private static final String PUSHES = "SELECT count(*) FROM shrine.outbox_events "
            + "WHERE event_type = 'ULAK_DEVICE_PUSH' AND payload LIKE ?";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    private Organization organization;
    private User owner;
    private User admin;
    private Device device;
    private DeviceEnrollment enrollment;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        grantEveryAppToEveryone(organization);
        String domain = uniqueDomain();
        owner = createActiveMember(organization, domain, OrganizationMemberRole.OWNER).getUser();
        admin = createActiveMember(organization, domain, OrganizationMemberRole.ADMIN).getUser();
        device = saveDevice(organization, admin.getId());
        enrollment = saveActiveEnrollment(device);
    }

    private Device saveDevice(Organization owningOrganization, UUID ownerUserId) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .status(DeviceStatus.ENROLLED)
                .ownerUserId(ownerUserId)
                .build());
    }

    private DeviceEnrollment saveActiveEnrollment(Device enrolledDevice) {
        return deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(enrolledDevice.getOrganizationId())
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

    private ResultActions retire(User user, Device target, String serialNumber) throws Exception {
        return mockMvc.perform(post("/devices/" + target.getId() + "/retire")
                .with(jwtOf(user))
                .header(CommonConstant.HEADER_ORGANIZATION_ID, organization.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"serialNumber\":\"" + serialNumber + "\",\"reason\":\"Owner left the company\"}"));
    }

    @Nested
    @DisplayName("POST /devices/{deviceId}/retire")
    class Retire {

        @Test
        @DisplayName("An OWNER's retirement queues the removal of the enrollment profile, ends the owner link, and is "
                + "pushed and audited once")
        void owner_queuesRetirementWithTrail() throws Exception {
            // Act and Assert: 202 with the queued removal and its deadline.
            retire(owner, device, device.getSerialNumber())
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.requestType").value("REMOVE_PROFILE"))
                    .andExpect(jsonPath("$.data.status").value("QUEUED"))
                    .andExpect(jsonPath("$.data.deadlineAt").exists());

            // Assert: one removal of the enrollment profile with its requester and deadline, and one push.
            assertEquals(1L, count("SELECT count(*) FROM shrine.device_commands WHERE device_id = ? "
                    + "AND profile_identifier = 'com.korur.ulak.enrollment' AND requested_by_user_id = ? "
                    + "AND deadline_at IS NOT NULL", device.getId(), owner.getId()));
            assertEquals(1L, count(PUSHES, "%" + enrollment.getId() + "%"));
            // The owner link is ended, while the Mac stays listed until it checks out.
            assertEquals(1L, count("SELECT count(*) FROM shrine.devices WHERE id = ? AND owner_user_id IS NULL "
                    + "AND deleted = FALSE", device.getId()));
            // One audit row naming the former owner.
            assertEquals(1L, count(AUDITS_OF_DEVICE + " AND old_values::text LIKE ?", device.getId(),
                    "%" + admin.getId() + "%"));
        }

        @Test
        @DisplayName("A second retirement of the same Mac answers 409 DEV_STA_004 and queues nothing more")
        void secondRetirement_isRefused() throws Exception {
            // Arrange: the Mac is already being retired.
            retire(owner, device, device.getSerialNumber()).andExpect(status().isAccepted());

            // Act and Assert
            retire(owner, device, device.getSerialNumber())
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_004"));
            assertEquals(1L, count(RETIREMENTS_OF_DEVICE, device.getId()));
            assertEquals(1L, count(AUDITS_OF_DEVICE, device.getId()));
        }

        @Test
        @DisplayName("An ADMIN is refused with 403 and nothing is queued")
        void admin_isRefused() throws Exception {
            // Act and Assert: only an OWNER retires a Mac.
            retire(admin, device, device.getSerialNumber()).andExpect(status().isForbidden());
            assertEquals(0L, count(RETIREMENTS_OF_DEVICE, device.getId()));
        }

        @Test
        @DisplayName("A wrong serial answers 400 DEV_API_001 and queues and audits nothing")
        void wrongSerial_isRefused() throws Exception {
            // Act and Assert: the serial typed back names another Mac.
            retire(owner, device, "C02NOTTHISMAC")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("DEV_API_001"));
            assertEquals(0L, count(RETIREMENTS_OF_DEVICE, device.getId()));
            assertEquals(0L, count(AUDITS_OF_DEVICE, device.getId()));
            assertEquals(1L, count("SELECT count(*) FROM shrine.devices WHERE id = ? AND owner_user_id = ?",
                    device.getId(), admin.getId()));
        }

        @Test
        @DisplayName("A device of another organization answers 404 DEV_NOT_001 and queues nothing")
        void deviceOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange: a managed Mac of another organization.
            Device otherDevice = saveDevice(createOrganization(), null);
            saveActiveEnrollment(otherDevice);

            // Act and Assert
            retire(owner, otherDevice, otherDevice.getSerialNumber())
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
            assertEquals(0L, count(RETIREMENTS_OF_DEVICE, otherDevice.getId()));
        }

        @Test
        @DisplayName("After three retirements in the hour a fourth answers 429, while a lock still passes")
        void fourthRetirement_isRefusedButLockPasses() throws Exception {
            // Arrange: three Macs retired in the hour spend the retirement budget.
            for (int retired = 0; retired < 3; retired++) {
                Device leaving = saveDevice(organization, null);
                saveActiveEnrollment(leaving);
                retire(owner, leaving, leaving.getSerialNumber()).andExpect(status().isAccepted());
            }

            // Act and Assert: the fourth retirement is refused and writes nothing.
            retire(owner, device, device.getSerialNumber()).andExpect(status().isTooManyRequests());
            assertEquals(0L, count(RETIREMENTS_OF_DEVICE, device.getId()));
            assertEquals(0L, count(AUDITS_OF_DEVICE, device.getId()));
            // The lock and erase budget is apart, so a lost Mac can still be locked.
            mockMvc.perform(post("/devices/" + device.getId() + "/lock")
                    .with(jwtOf(owner))
                    .header(CommonConstant.HEADER_ORGANIZATION_ID, organization.getId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"serialNumber\":\"" + device.getSerialNumber() + "\",\"reason\":\"Lost\"}"))
                    .andExpect(status().isAccepted());
        }
    }
}
