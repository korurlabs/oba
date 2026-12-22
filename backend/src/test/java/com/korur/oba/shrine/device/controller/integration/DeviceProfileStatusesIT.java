package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs GET /devices/{deviceId}/profiles through the whole security chain against PostgreSQL.
 *
 * Bigger picture:
 * The list is for organization admins only, compares the Mac's stored ProfileList answer with the
 * organization's profiles, and answers a device of another organization like a missing one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("GET /devices/{deviceId}/profiles")
class DeviceProfileStatusesIT extends AbstractTenantIT {

    private static final Instant REPORTED_AT = Instant.parse("2026-12-22T09:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceProfileRepository deviceProfileRepository;

    @Autowired
    private DeviceInventoryRepository deviceInventoryRepository;

    /** A live enrolled device of the tenant's organization. */
    private Device aDevice(Tenant tenant) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(tenant.organization().getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .status(DeviceStatus.ENROLLED)
                .build());
    }

    /** A stored device profile of the tenant's organization. */
    private DeviceProfile aProfile(Tenant tenant, String identifier, String displayName) {
        return deviceProfileRepository.saveAndFlush(DeviceProfile.builder()
                .organizationId(tenant.organization().getId())
                .identifier(identifier)
                .displayName(displayName)
                .version(1)
                .payloadPlist("<plist/>")
                .payloadSha256("b".repeat(64))
                .signedProfileBase64("c2lnbmVk")
                .build());
    }

    @Test
    @DisplayName("An admin sees each profile by name as outdated or missing against the Mac's latest answer")
    void admin_seesProfilesAgainstTheLatestAnswer() throws Exception {
        // Arrange: two profiles; the Mac listed only the firewall, which Ulak never confirmed installing.
        Tenant tenant = newTenant();
        Device device = aDevice(tenant);
        aProfile(tenant, "com.example.passcode." + uniqueSuffix(), "Passcode");
        String firewall = "com.example.firewall." + uniqueSuffix();
        aProfile(tenant, firewall, "Firewall");
        deviceInventoryRepository.saveAndFlush(DeviceInventory.builder()
                .organizationId(device.getOrganizationId())
                .deviceId(device.getId())
                .kind(DeviceInventoryKind.PROFILE_LIST)
                .data(Map.of("PayloadIdentifiers", List.of(firewall)))
                .collectedAt(REPORTED_AT)
                .build());

        // Act and Assert: the firewall is outdated, the passcode missing, both with the answer's read time.
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + device.getId() + "/profiles"),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].displayName", contains("Firewall", "Passcode")))
                .andExpect(jsonPath("$.data[*].state", contains("OUTDATED", "MISSING")))
                .andExpect(jsonPath("$.data[0].identifier").value(firewall))
                .andExpect(jsonPath("$.data[0].version").value(1))
                .andExpect(jsonPath("$.data[0].installStatus").doesNotExist())
                .andExpect(jsonPath("$.data[0].reportedAt").value("2026-12-22T09:00:00Z"));
    }

    @Test
    @DisplayName("The profiles of another organization's device are not found")
    void deviceOfAnotherOrganization_isNotFound() throws Exception {
        // Arrange: a device of another organization.
        Tenant tenant = newTenant();
        Device foreign = aDevice(newTenant());

        // Act and Assert: it answers like a missing device.
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + foreign.getId() + "/profiles"),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
    }

    @Test
    @DisplayName("A member who is not an admin is refused")
    void member_isForbidden() throws Exception {
        // Arrange: a device of the member's organization.
        Tenant tenant = newTenant();
        Device device = aDevice(tenant);

        // Act and Assert: the member is refused.
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + device.getId() + "/profiles"),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden());
    }
}
