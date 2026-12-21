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
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Locks and erases a Mac through the API against the Flyway-migrated schema: the queued command, its
 * push, its audit row and the refusals that write nothing.
 */
class DeviceActionIT extends ObaIntegrationTest {

    private static final String COMMANDS_OF_DEVICE = "SELECT count(*) FROM shrine.device_commands "
            + "WHERE device_id = ? AND request_type::text = ?";
    private static final String AUDITS_OF_DEVICE = "SELECT count(*) FROM dojo.audit_logs WHERE entity_id = ? "
            + "AND action = ?";
    private static final String PUSHES = "SELECT count(*) FROM shrine.outbox_events "
            + "WHERE event_type = 'ULAK_DEVICE_PUSH' AND payload LIKE ?";
    private static final String OWNER_EMAILS = "SELECT count(*) FROM shrine.outbox_events "
            + "WHERE event_type = 'ULAK_DEVICE_OWNER_EMAIL' AND payload LIKE ?";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private AESEncryptionService aesEncryptionService;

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
        device = saveDevice(organization);
        enrollment = saveActiveEnrollment(device);
    }

    private Device saveDevice(Organization owningOrganization) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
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

    private ResultActions act(User user, UUID deviceId, String action, String body) throws Exception {
        return mockMvc.perform(post("/devices/" + deviceId + "/" + action)
                .with(jwtOf(user))
                .header(CommonConstant.HEADER_ORGANIZATION_ID, organization.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String lockBody(String serialNumber) {
        return "{\"serialNumber\":\"" + serialNumber + "\",\"reason\":\"Reported stolen\","
                + "\"message\":\"Call Korur\"}";
    }

    private String eraseBody(String serialNumber) {
        return "{\"serialNumber\":\"" + serialNumber + "\",\"reason\":\"Stolen and not recovered\"}";
    }

    @Nested
    @DisplayName("POST /devices/{deviceId}/lock")
    class Lock {

        @Test
        @DisplayName("An OWNER's lock is queued with a stored PIN, pushed, audited and emailed once, and the PIN is never "
                + "returned or audited")
        void owner_queuesLockWithTrail() throws Exception {
            // Act and Assert: 202 with the queued command and no PIN.
            act(owner, device.getId(), "lock", lockBody(device.getSerialNumber()))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.requestType").value("DEVICE_LOCK"))
                    .andExpect(jsonPath("$.data.status").value("QUEUED"))
                    .andExpect(jsonPath("$.data.deadlineAt").exists())
                    .andExpect(jsonPath("$.data.pin").doesNotExist());

            // Assert: one command with its requester and deadline, one push and one audit row.
            assertEquals(1L, count(COMMANDS_OF_DEVICE, device.getId(), "DEVICE_LOCK"));
            assertEquals(1L, count("SELECT count(*) FROM shrine.device_commands WHERE device_id = ? "
                    + "AND requested_by_user_id = ? AND deadline_at IS NOT NULL AND lock_pin_encrypted IS NOT NULL",
                    device.getId(), owner.getId()));
            assertEquals(1L, count(PUSHES, "%" + enrollment.getId() + "%"));
            assertEquals(1L, count(AUDITS_OF_DEVICE, device.getId(), "DEVICE_LOCKED"));
            // One email to the organization's only OWNER.
            assertEquals(1L, count(OWNER_EMAILS, "%DEVICE_LOCK_REQUESTED%" + device.getSerialNumber() + "%"));
            // The stored PIN is six digits and appears in no audit value and not in the payload.
            String lockPin = aesEncryptionService.decrypt(jdbcTemplate.queryForObject(
                    "SELECT lock_pin_encrypted FROM shrine.device_commands WHERE device_id = ?", String.class,
                    device.getId()));
            assertEquals(6, lockPin.length());
            // The stored payload never holds the PIN; it joins the command only at delivery.
            String storedPayload = aesEncryptionService.decrypt(jdbcTemplate.queryForObject(
                    "SELECT payload_plist_encrypted FROM shrine.device_commands WHERE device_id = ?", String.class,
                    device.getId()));
            assertFalse(storedPayload.contains("<key>PIN</key>"));
            assertEquals(0L, count("SELECT count(*) FROM dojo.audit_logs WHERE entity_id = ? "
                    + "AND new_values::text LIKE ?", device.getId(), "%\"" + lockPin + "\"%"));
            assertEquals(0L, count(OWNER_EMAILS, "%" + lockPin + "%"));
        }

        @Test
        @DisplayName("An ADMIN is refused with 403 and nothing is queued")
        void admin_isRefused() throws Exception {
            // Act and Assert
            act(admin, device.getId(), "lock", lockBody(device.getSerialNumber())).andExpect(status().isForbidden());
            assertEquals(0L, count(COMMANDS_OF_DEVICE, device.getId(), "DEVICE_LOCK"));
        }

        @Test
        @DisplayName("A wrong serial answers 400 DEV_API_001 and queues and audits nothing")
        void wrongSerial_isRefused() throws Exception {
            // Act and Assert
            act(owner, device.getId(), "lock", lockBody("C02NOTTHISMAC"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("DEV_API_001"));
            assertEquals(0L, count(COMMANDS_OF_DEVICE, device.getId(), "DEVICE_LOCK"));
            assertEquals(0L, count(AUDITS_OF_DEVICE, device.getId(), "DEVICE_LOCKED"));
            assertEquals(0L, count(OWNER_EMAILS, "%" + device.getSerialNumber() + "%"));
        }

        @Test
        @DisplayName("A Mac without an ACTIVE enrollment answers 409 DEV_STA_001 and audits nothing")
        void unenrolledMac_isRefused() throws Exception {
            // Arrange: a Mac that never enrolled.
            Device unenrolled = saveDevice(organization);

            // Act and Assert
            act(owner, unenrolled.getId(), "lock", lockBody(unenrolled.getSerialNumber()))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_001"));
            assertEquals(0L, count(AUDITS_OF_DEVICE, unenrolled.getId(), "DEVICE_LOCKED"));
        }

        @Test
        @DisplayName("A device of another organization answers 404 DEV_NOT_001")
        void deviceOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange: a managed Mac of another organization.
            Device otherDevice = saveDevice(createOrganization());
            saveActiveEnrollment(otherDevice);

            // Act and Assert
            act(owner, otherDevice.getId(), "lock", lockBody(otherDevice.getSerialNumber()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
            assertEquals(0L, count(COMMANDS_OF_DEVICE, otherDevice.getId(), "DEVICE_LOCK"));
        }
    }

    @Nested
    @DisplayName("POST /devices/{deviceId}/erase")
    class Erase {

        @Test
        @DisplayName("An OWNER's erase is queued, audited once and emailed to the OWNER")
        void owner_queuesEraseWithTrail() throws Exception {
            // Act and Assert
            act(owner, device.getId(), "erase", eraseBody(device.getSerialNumber()))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.requestType").value("ERASE_DEVICE"));
            assertEquals(1L, count(COMMANDS_OF_DEVICE, device.getId(), "ERASE_DEVICE"));
            assertEquals(1L, count(AUDITS_OF_DEVICE, device.getId(), "DEVICE_ERASED"));
            assertEquals(1L, count(OWNER_EMAILS, "%DEVICE_ERASE_REQUESTED%" + device.getSerialNumber() + "%"));
        }

        @Test
        @DisplayName("An ADMIN is refused with 403 and nothing is queued")
        void admin_isRefused() throws Exception {
            // Act and Assert
            act(admin, device.getId(), "erase", eraseBody(device.getSerialNumber())).andExpect(status().isForbidden());
            assertEquals(0L, count(COMMANDS_OF_DEVICE, device.getId(), "ERASE_DEVICE"));
        }

        @Test
        @DisplayName("Locks and erases share a budget: after three in the hour a fourth answers 429 and is "
                + "neither queued nor audited")
        void fourthAction_isRefused() throws Exception {
            // Arrange: two locks and an erase spend the budget.
            act(owner, device.getId(), "lock", lockBody(device.getSerialNumber())).andExpect(status().isAccepted());
            act(owner, device.getId(), "lock", lockBody(device.getSerialNumber())).andExpect(status().isAccepted());
            act(owner, device.getId(), "erase", eraseBody(device.getSerialNumber())).andExpect(status().isAccepted());

            // Act and Assert
            act(owner, device.getId(), "erase", eraseBody(device.getSerialNumber()))
                    .andExpect(status().isTooManyRequests());
            assertEquals(1L, count(COMMANDS_OF_DEVICE, device.getId(), "ERASE_DEVICE"));
            assertEquals(1L, count(AUDITS_OF_DEVICE, device.getId(), "DEVICE_ERASED"));
            assertEquals(1L, count(OWNER_EMAILS, "%DEVICE_ERASE_REQUESTED%" + device.getSerialNumber() + "%"));
        }

        @Test
        @DisplayName("A request without a serial answers 422 and queues nothing")
        void missingSerial_isRefused() throws Exception {
            // Act and Assert
            act(owner, device.getId(), "erase", "{\"reason\":\"Stolen\"}").andExpect(status().isUnprocessableEntity());
            assertEquals(0L, count(COMMANDS_OF_DEVICE, device.getId(), "ERASE_DEVICE"));
        }

        @Test
        @DisplayName("A Mac without an ACTIVE enrollment answers 409 DEV_STA_001 and queues and audits nothing")
        void unenrolledMac_isRefused() throws Exception {
            // Arrange: a Mac that never enrolled.
            Device unenrolled = saveDevice(organization);

            // Act and Assert
            act(owner, unenrolled.getId(), "erase", eraseBody(unenrolled.getSerialNumber()))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_001"));
            assertEquals(0L, count(COMMANDS_OF_DEVICE, unenrolled.getId(), "ERASE_DEVICE"));
            assertEquals(0L, count(AUDITS_OF_DEVICE, unenrolled.getId(), "DEVICE_ERASED"));
        }

        @Test
        @DisplayName("A device of another organization answers 404 DEV_NOT_001 and queues and audits nothing")
        void deviceOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange: a managed Mac of another organization.
            Device otherDevice = saveDevice(createOrganization());
            saveActiveEnrollment(otherDevice);

            // Act and Assert
            act(owner, otherDevice.getId(), "erase", eraseBody(otherDevice.getSerialNumber()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
            assertEquals(0L, count(COMMANDS_OF_DEVICE, otherDevice.getId(), "ERASE_DEVICE"));
            assertEquals(0L, count(AUDITS_OF_DEVICE, otherDevice.getId(), "DEVICE_ERASED"));
        }
    }
}
