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

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceInstalledAppRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs GET /devices/{deviceId}/installed-apps through the whole security chain against PostgreSQL.
 *
 * Bigger picture:
 * The list is for organization admins only, shows only the device's apps, and answers a device of
 * another organization like a missing one, so its id reveals nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@DisplayName("GET /devices/{deviceId}/installed-apps")
class DeviceInstalledAppsIT extends AbstractTenantIT {

    private static final Instant COLLECTED_AT = Instant.parse("2026-12-21T09:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceInstalledAppRepository deviceInstalledAppRepository;

    /** A live enrolled device of the tenant's organization. */
    private Device aDevice(Tenant tenant) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(tenant.organization().getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .status(DeviceStatus.ENROLLED)
                .build());
    }

    /** A stored app of the device. */
    private void anApp(Device device, String bundleId, String name, String version) {
        deviceInstalledAppRepository.saveAndFlush(DeviceInstalledApp.builder()
                .organizationId(device.getOrganizationId())
                .deviceId(device.getId())
                .bundleId(bundleId)
                .name(name)
                .version(version)
                .collectedAt(COLLECTED_AT)
                .build());
    }

    @Test
    @DisplayName("An admin pages through the device's apps by name, without other devices' apps")
    void admin_pagesAppsByName() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        Device device = aDevice(tenant);
        anApp(device, "us.zoom.xos", "Zoom", "6.3.0");
        anApp(device, "com.apple.Safari", "Safari", "18.2");
        anApp(device, null, "Arc Helper", null);
        anApp(aDevice(tenant), "com.example.other", "Other Mac App", "1.0");

        // Act and Assert
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + device.getId() + "/installed-apps")
                                .param("amount", "2"),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagination.totalElements").value(3))
                .andExpect(jsonPath("$.data[*].name", contains("Arc Helper", "Safari")))
                .andExpect(jsonPath("$.data[0].bundleId").doesNotExist())
                .andExpect(jsonPath("$.data[1].bundleId").value("com.apple.Safari"))
                .andExpect(jsonPath("$.data[1].version").value("18.2"))
                .andExpect(jsonPath("$.data[1].collectedAt").value("2026-12-21T09:00:00Z"));
    }

    @Test
    @DisplayName("The apps of another organization's device are not found")
    void deviceOfAnotherOrganization_isNotFound() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        Device foreign = aDevice(newTenant());

        // Act and Assert
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + foreign.getId() + "/installed-apps"),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEV_NOT_001"));
    }

    @Test
    @DisplayName("A member who is not an admin is refused")
    void member_isForbidden() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        Device device = aDevice(tenant);

        // Act and Assert
        mockMvc.perform(in(tenant, MockMvcRequestBuilders.get("/devices/" + device.getId() + "/installed-apps"),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden());
    }
}
