package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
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
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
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

/**
 * Purpose:
 * Runs POST /devices/{deviceId}/commands/refresh against the Flyway-migrated PostgreSQL schema, with the
 * access interceptor, the device-row lock, the command queue and the push outbox.
 *
 * Bigger picture:
 * Only the real stack shows that the queued commands name the admin, that each one creates its push in the
 * same transaction, and that a refused request leaves neither a command nor a push.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Refreshing a managed Mac's inventory")
class DeviceInventoryRefreshIT extends ObaIntegrationTest {

    private static final String COMMANDS_OF_DEVICE = "SELECT count(*) FROM shrine.device_commands "
            + "WHERE device_id = ?";
    private static final String COMMANDS_OF_ADMIN = "SELECT count(*) FROM shrine.device_commands "
            + "WHERE device_id = ? AND requested_by_user_id = ? AND status::text = 'QUEUED'";
    private static final String PUSHES = "SELECT count(*) FROM shrine.outbox_events "
            + "WHERE event_type = 'ULAK_DEVICE_PUSH' AND payload LIKE ?";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    private Organization organization;
    private User owner;
    private User admin;
    private User member;
    private Device device;
    private DeviceEnrollment enrollment;

    /**
     * Purpose:
     * An organization with an OWNER, an ADMIN and a MEMBER, and one enrolled Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        grantEveryAppToEveryone(organization);
        String domain = uniqueDomain();
        owner = createActiveMember(organization, domain, OrganizationMemberRole.OWNER).getUser();
        admin = createActiveMember(organization, domain, OrganizationMemberRole.ADMIN).getUser();
        member = createActiveMember(organization, domain, OrganizationMemberRole.MEMBER).getUser();
        device = saveDevice(organization);
        enrollment = saveActiveEnrollment(device);
    }

    /**
     * Purpose:
     * A live device of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param owningOrganization the organization that manages the device
     * @return the device
     */
    private Device saveDevice(Organization owningOrganization) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
    }

    /**
     * Purpose:
     * The ACTIVE enrollment of the device.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param enrolledDevice the device
     * @return the enrollment
     */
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

    /**
     * Purpose:
     * Calls the endpoint as the user in the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param user     the caller
     * @param deviceId the device ID
     * @return the result
     * @throws Exception when the call fails
     */
    private ResultActions refresh(User user, UUID deviceId) throws Exception {
        return mockMvc.perform(post("/devices/" + deviceId + "/commands/refresh")
                .with(jwtOf(user))
                .header(CommonConstant.HEADER_ORGANIZATION_ID, organization.getId()));
    }

    /**
     * Purpose:
     * The endpoint as admins and others call it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("POST /devices/{deviceId}/commands/refresh")
    class Refresh {

        /**
         * Purpose:
         * An admin queues every inventory command, each naming the admin and pushed.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("An ADMIN queues every inventory command with the admin as requester, and each is pushed")
        void admin_queuesEveryInventoryCommand() throws Exception {
            // Arrange
            int inventoryCommands = DeviceInventoryConstant.INVENTORY_REQUEST_TYPES.size();

            // Act and Assert: 202 with the queued commands in the order the Mac runs them.
            refresh(admin, device.getId())
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.length()").value(inventoryCommands))
                    .andExpect(jsonPath("$.data[0].requestType").value("DEVICE_INFORMATION"))
                    .andExpect(jsonPath("$.data[0].status").value("QUEUED"))
                    .andExpect(jsonPath("$.data[0].requestedBy.id").value(admin.getId().toString()));

            // Assert: one command of each kind naming the admin, and one push per command.
            assertEquals((long) inventoryCommands, count(COMMANDS_OF_ADMIN, device.getId(), admin.getId()));
            assertEquals((long) inventoryCommands, count(PUSHES, "%" + enrollment.getId() + "%"));
        }

        /**
         * Purpose:
         * An OWNER may refresh too, as the role check is at least ADMIN.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("An OWNER queues the inventory commands too")
        void owner_queuesInventoryCommands() throws Exception {
            // Act and Assert
            refresh(owner, device.getId()).andExpect(status().isAccepted());
            assertEquals((long) DeviceInventoryConstant.INVENTORY_REQUEST_TYPES.size(),
                    count(COMMANDS_OF_ADMIN, device.getId(), owner.getId()));
        }

        /**
         * Purpose:
         * A second refresh while the commands still wait queues nothing more.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A second refresh while the commands still wait queues and pushes nothing more")
        void secondRefresh_queuesNothingMore() throws Exception {
            // Arrange
            long inventoryCommands = DeviceInventoryConstant.INVENTORY_REQUEST_TYPES.size();
            refresh(admin, device.getId()).andExpect(status().isAccepted());

            // Act and Assert: 202 with no new command.
            refresh(admin, device.getId())
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.length()").value(0));
            assertEquals(inventoryCommands, count(COMMANDS_OF_DEVICE, device.getId()));
            assertEquals(inventoryCommands, count(PUSHES, "%" + enrollment.getId() + "%"));
        }

        /**
         * Purpose:
         * A MEMBER is refused and nothing is queued.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A MEMBER is refused with 403 and nothing is queued")
        void member_isRefused() throws Exception {
            // Act and Assert
            refresh(member, device.getId()).andExpect(status().isForbidden());
            assertEquals(0L, count(COMMANDS_OF_DEVICE, device.getId()));
        }

        /**
         * Purpose:
         * A device of another organization answers like a missing one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A device of another organization answers 404 DEV_NOT_001 and nothing is queued")
        void deviceOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange
            Device otherDevice = saveDevice(createOrganization());
            saveActiveEnrollment(otherDevice);

            // Act and Assert
            refresh(admin, otherDevice.getId())
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
            assertEquals(0L, count(COMMANDS_OF_DEVICE, otherDevice.getId()));
        }

        /**
         * Purpose:
         * A device without an ACTIVE enrollment is refused and nothing is queued.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A device without an ACTIVE enrollment answers 409 DEV_STA_001 and nothing is queued")
        void unenrolledDevice_isConflict() throws Exception {
            // Arrange
            Device unenrolled = saveDevice(organization);

            // Act and Assert
            refresh(admin, unenrolled.getId())
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_001"));
            assertEquals(0L, count(COMMANDS_OF_DEVICE, unenrolled.getId()));
        }
    }
}
