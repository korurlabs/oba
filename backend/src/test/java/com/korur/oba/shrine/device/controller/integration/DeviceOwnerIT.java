package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs PUT /devices/{deviceId}/owner against the Flyway-migrated PostgreSQL schema, with the access
 * interceptor, the owner rule and the audit row.
 *
 * Bigger picture:
 * Only the real stack shows that the audit row commits with the change, that a refused change leaves none,
 * and that the owner the Mac reports never sets the owner by itself.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Assigning the owner of a managed Mac")
class DeviceOwnerIT extends AbstractTenantIT {

    private static final String AUDIT_ROWS = "SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ?::uuid "
            + "AND action = 'DEVICE_OWNER_ASSIGNED' AND entity_id = ?::uuid";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceService deviceService;

    /**
     * Purpose:
     * A live device of the tenant's organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param tenant the tenant
     * @return the device
     */
    private Device aDevice(Tenant tenant) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(tenant.organization().getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
    }

    /**
     * Purpose:
     * The body that names the owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param ownerUserId the owner
     * @return the JSON body
     */
    private static String ownerBody(UUID ownerUserId) {
        return "{\"ownerUserId\":\"" + ownerUserId + "\"}";
    }

    /**
     * Purpose:
     * The endpoint as an admin and others call it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("PUT /devices/{deviceId}/owner")
    class AssignOwner {

        /**
         * Purpose:
         * An admin assigns a member; the owner is stored and one audit row is written.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An admin assigns a member, and the change is stored and audited")
        void adminAssignsMember_storesAndAudits() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Device device = aDevice(tenant);
            User member = tenant.member().getUser();

            // Act and Assert: the response names the owner.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put("/devices/" + device.getId() + "/owner"),
                            jwtOf(tenant.admin().getUser()), ownerBody(member.getId())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.owner.id").value(member.getId().toString()))
                    .andExpect(jsonPath("$.data.serialNumber").value(device.getSerialNumber()));

            // Assert: the owner is stored and audited once with the new owner.
            assertEquals(member.getId(), deviceRepository.findById(device.getId()).orElseThrow().getOwnerUserId());
            assertEquals(1L, count(AUDIT_ROWS + " AND new_values ->> 'ownerUserId' = ?", tenant.id(),
                    device.getId(), member.getId().toString()));
        }

        /**
         * Purpose:
         * A member of another organization is refused, and nothing is stored or audited.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A person of another organization is refused with 404 DEV_NOT_002")
        void personOfAnotherOrganization_isRefused() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Tenant other = newTenant();
            Device device = aDevice(tenant);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put("/devices/" + device.getId() + "/owner"),
                            jwtOf(tenant.admin().getUser()), ownerBody(other.member().getUser().getId())))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_002"));
            assertEquals(0L, count(AUDIT_ROWS, tenant.id(), device.getId()));
        }

        /**
         * Purpose:
         * An agent of the organization is refused, because findings must reach a person.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An agent of the organization is refused with 404 DEV_NOT_002")
        void agent_isRefused() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Device device = aDevice(tenant);
            String agentId = createAgent(tenant, "Agent " + uniqueSuffix(), AgentFlow.API, AgentProvider.OPENAI,
                    "KAZAN");

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put("/devices/" + device.getId() + "/owner"),
                            jwtOf(tenant.admin().getUser()), ownerBody(UUID.fromString(agentId))))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_002"));
        }

        /**
         * Purpose:
         * A device of another organization answers like a missing one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device of another organization answers 404 DEV_NOT_001")
        void deviceOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Tenant other = newTenant();
            Device otherDevice = aDevice(other);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put("/devices/" + otherDevice.getId() + "/owner"),
                            jwtOf(tenant.admin().getUser()), ownerBody(tenant.member().getUser().getId())))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
        }

        /**
         * Purpose:
         * A MEMBER may not assign owners.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A MEMBER gets 403")
        void member_isForbidden() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            Device device = aDevice(tenant);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put("/devices/" + device.getId() + "/owner"),
                            jwtOf(tenant.member().getUser()), ownerBody(tenant.member().getUser().getId())))
                    .andExpect(status().isForbidden());
            assertEquals(0L, count(AUDIT_ROWS, tenant.id(), device.getId()));
        }
    }

    /**
     * Purpose:
     * The owner the Mac reports.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Recording the owner the Mac reports")
    class RecordSuggestedOwner {

        /**
         * Purpose:
         * The reported email is stored as a suggestion, and the owner stays empty.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A reported owner is stored as a suggestion and never sets the owner")
        void reportedOwner_isSuggestionOnly() {
            // Arrange
            Tenant tenant = newTenant();
            Device device = aDevice(tenant);
            String email = tenant.member().getUser().getEmail();

            // Act
            deviceService.recordSuggestedOwner(tenant.organization().getId(), device.getId(), email.toUpperCase());

            // Assert
            Device stored = deviceRepository.findById(device.getId()).orElseThrow();
            assertEquals(email.toLowerCase(), stored.getSuggestedOwnerEmail());
            assertNull(stored.getOwnerUserId());
        }
    }
}
