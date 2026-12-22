package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.shrine.device.dto.DeviceConnectMessage;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceConnectStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceCheckInService;
import com.korur.oba.shrine.device.service.DeviceRetireService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Retires a Mac through the API against the Flyway-migrated schema: the queued removal, its push, the
 * ended owner link, its audit row and email, the refusals that write nothing, and the soft delete when the
 * Mac checks out.
 */
class DeviceRetireIT extends ObaIntegrationTest {

    private static final String RETIREMENTS_OF_DEVICE = "SELECT count(*) FROM shrine.device_commands "
            + "WHERE device_id = ? AND request_type::text = 'REMOVE_PROFILE'";
    private static final String AUDITS_OF_DEVICE = "SELECT count(*) FROM dojo.audit_logs WHERE entity_id = ? "
            + "AND action = 'DEVICE_RETIRED'";
    private static final String PUSHES = "SELECT count(*) FROM shrine.outbox_events "
            + "WHERE event_type = 'ULAK_DEVICE_PUSH' AND payload LIKE ?";
    private static final String OWNER_EMAILS = "SELECT count(*) FROM shrine.outbox_events "
            + "WHERE event_type = 'ULAK_DEVICE_OWNER_EMAIL' AND payload LIKE ?";
    private static final String DELETED_DEVICE = "SELECT count(*) FROM shrine.devices WHERE id = ? AND deleted = TRUE "
            + "AND status::text = 'UNENROLLED'";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private DeviceRetireService deviceRetireService;

    @Autowired
    private DeviceCheckInService deviceCheckInService;

    @Autowired
    private PlatformTransactionManager transactionManager;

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

    /**
     * Runs the end of a CheckOut of the Mac: the device marked UNENROLLED under its row lock, then the
     * retirement finished, in one transaction.
     */
    private boolean checkOut(Device target, UUID enrollmentId) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(state -> {
            Device locked = deviceRepository.findByIdAndOrganizationIdForUpdate(target.getId(),
                    target.getOrganizationId()).orElseThrow();
            locked.setStatus(DeviceStatus.UNENROLLED);
            return deviceRetireService.finishRetirement(locked, enrollmentId);
        });
    }

    /**
     * Sends the Mac's answer to its retirement's removal, as the Mac reports it after the command was sent.
     */
    private void answerRemoval(DeviceConnectStatus answer) {
        UUID commandUuid = jdbcTemplate.queryForObject("SELECT command_uuid FROM shrine.device_commands "
                + "WHERE device_id = ? AND deadline_at IS NOT NULL", UUID.class, device.getId());
        jdbcTemplate.update("UPDATE shrine.device_commands SET status = 'SENT', sent_at = now() "
                + "WHERE command_uuid = ?", commandUuid);
        deviceCheckInService.connect(new UlakDevicePrincipal(organization.getId(), UUID.randomUUID(), device.getId(),
                enrollment.getId()), new DeviceConnectMessage(answer, commandUuid, "<plist/>", "<plist/>"));
    }

    @Nested
    @DisplayName("POST /devices/{deviceId}/retire")
    class Retire {

        @Test
        @DisplayName("An OWNER's retirement queues the removal of the enrollment profile, ends the owner link, and is "
                + "pushed, audited and emailed once")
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
            // One audit row naming the former owner, and one email to the organization's only OWNER.
            assertEquals(1L, count(AUDITS_OF_DEVICE + " AND old_values::text LIKE ?", device.getId(),
                    "%" + admin.getId() + "%"));
            assertEquals(1L, count(OWNER_EMAILS, "%DEVICE_RETIRE_REQUESTED%" + device.getSerialNumber() + "%"));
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
        @DisplayName("A wrong serial answers 400 DEV_API_001 and queues, audits and emails nothing")
        void wrongSerial_isRefused() throws Exception {
            // Act and Assert: the serial typed back names another Mac.
            retire(owner, device, "C02NOTTHISMAC")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("DEV_API_001"));
            assertEquals(0L, count(RETIREMENTS_OF_DEVICE, device.getId()));
            assertEquals(0L, count(AUDITS_OF_DEVICE, device.getId()));
            assertEquals(0L, count(OWNER_EMAILS, "%" + device.getSerialNumber() + "%"));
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

    @Nested
    @DisplayName("Finishing a retirement when the Mac checks out")
    class FinishRetirement {

        @Test
        @DisplayName("A Mac being retired is soft deleted as UNENROLLED and leaves the device list")
        void retiringMac_isDeleted() throws Exception {
            // Arrange: the OWNER retired the Mac.
            retire(owner, device, device.getSerialNumber()).andExpect(status().isAccepted());

            // Act: the Mac checks out.
            boolean retired = checkOut(device, enrollment.getId());

            // Assert: the row stays, deleted and UNENROLLED, and is no longer found.
            assertTrue(retired);
            assertEquals(1L, count(DELETED_DEVICE, device.getId()));
            assertTrue(deviceRepository.findByIdAndOrganizationId(device.getId(), organization.getId()).isEmpty());
        }

        @Test
        @DisplayName("A retirement whose removal the CheckOut canceled is still finished")
        void canceledRemoval_isStillFinished() throws Exception {
            // Arrange: the OWNER retired the Mac and the CheckOut canceled the removal it no longer needs.
            retire(owner, device, device.getSerialNumber()).andExpect(status().isAccepted());
            jdbcTemplate.update("UPDATE shrine.device_commands SET status = 'CANCELED', completed_at = now() "
                    + "WHERE device_id = ?", device.getId());

            // Act: the Mac checks out.
            boolean retired = checkOut(device, enrollment.getId());

            // Assert: the device is soft deleted.
            assertTrue(retired);
            assertEquals(1L, count(DELETED_DEVICE, device.getId()));
        }

        @Test
        @DisplayName("A Mac that checks out without a retirement stays listed as UNENROLLED")
        void macWithoutRetirement_staysListed() {
            // Act: the Mac checks out with no retirement asked.
            boolean retired = checkOut(device, enrollment.getId());

            // Assert: the device is not deleted.
            assertFalse(retired);
            assertEquals(0L, count(DELETED_DEVICE, device.getId()));
            assertFalse(deviceRepository.findByIdAndOrganizationId(device.getId(), organization.getId()).isEmpty());
        }
    }

    @Nested
    @DisplayName("Finishing a retirement when the Mac acknowledges its removal")
    class FinishRetirementOnAcknowledgement {

        @Test
        @DisplayName("An acknowledged removal ends the enrollment as REMOVED and soft deletes the device")
        void acknowledgedRemoval_endsEnrollmentAndDeletesDevice() throws Exception {
            // Arrange: the OWNER retired the Mac.
            retire(owner, device, device.getSerialNumber()).andExpect(status().isAccepted());

            // Act: the Mac acknowledges the removal of its enrollment profile.
            answerRemoval(DeviceConnectStatus.ACKNOWLEDGED);

            // Assert: the enrollment ended as REMOVED and the device left the list, deleted and UNENROLLED.
            assertEquals(1L, count("SELECT count(*) FROM shrine.device_enrollments WHERE id = ? "
                    + "AND status::text = 'INACTIVE' AND deactivation_reason::text = 'REMOVED' "
                    + "AND deactivated_at IS NOT NULL", enrollment.getId()));
            assertEquals(1L, count(DELETED_DEVICE, device.getId()));
            assertEquals(1L, count("SELECT count(*) FROM shrine.device_commands WHERE device_id = ? "
                    + "AND status::text = 'ACKNOWLEDGED'", device.getId()));
        }

        @Test
        @DisplayName("An error answer to the removal leaves the enrollment ACTIVE and the device listed")
        void failedRemoval_keepsEnrollmentAndDevice() throws Exception {
            // Arrange: the OWNER retired the Mac.
            retire(owner, device, device.getSerialNumber()).andExpect(status().isAccepted());

            // Act: the Mac answers the removal with an error.
            answerRemoval(DeviceConnectStatus.ERROR);

            // Assert: the enrollment stays ACTIVE and the device stays listed.
            assertEquals(1L, count("SELECT count(*) FROM shrine.device_enrollments WHERE id = ? "
                    + "AND status::text = 'ACTIVE'", enrollment.getId()));
            assertEquals(0L, count(DELETED_DEVICE, device.getId()));
            assertFalse(deviceRepository.findByIdAndOrganizationId(device.getId(), organization.getId()).isEmpty());
        }
    }
}
