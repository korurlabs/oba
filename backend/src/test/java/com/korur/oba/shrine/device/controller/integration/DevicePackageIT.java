package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs the required app endpoints against the Flyway-migrated PostgreSQL schema, with the access interceptor
 * and the audit rows.
 *
 * Bigger picture:
 * A required app is installed with full rights on every Mac of the organization, so the tests prove that
 * nobody but an OWNER of that organization changes the list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("The apps every managed Mac must have")
class DevicePackageIT extends AbstractTenantIT {

    private static final String PATH = "/device-packages";
    private static final String AUDIT_ROWS = "SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ?::uuid "
            + "AND action = ? AND entity_id = ?::uuid";

    @Autowired
    private DevicePackageRepository devicePackageRepository;

    private static String aBody(String identifier, String version) {
        return "{\"identifier\":\"" + identifier + "\",\"displayName\":\"Korur Login\",\"bundleVersion\":\""
                + version + "\",\"packageUrl\":\"https://downloads.example.com/app.pkg\",\"packageSha256\":\""
                + "a".repeat(64) + "\",\"packageSizeBytes\":1000}";
    }

    private DevicePackage aRequiredPackage(Tenant tenant) {
        return devicePackageRepository.saveAndFlush(DevicePackage.builder()
                .organizationId(tenant.organization().getId())
                .identifier("com.example.app" + uniqueSuffix())
                .displayName("Example App")
                .bundleVersion("1.0")
                .packageUrl("https://downloads.example.com/app.pkg")
                .packageSha256("b".repeat(64))
                .packageSizeBytes(1000L)
                .manifestPlist("<plist/>")
                .required(true)
                .build());
    }

    @Nested
    @DisplayName("Registering a required app")
    class RegisterRequiredApp {

        @Test
        @DisplayName("An owner registers an app, replaces its package, and each change is audited")
        void owner_registersAndReplaces() throws Exception {
            // Arrange: an organization and an app it has not registered yet.
            Tenant tenant = newTenant();
            String identifier = "com.example.app" + uniqueSuffix();

            // Act: the app is registered twice, the second time with a newer version.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH), jwtOf(tenant.owner().getUser()),
                            aBody(identifier, "1.0")))
                    .andExpect(status().isOk());
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH), jwtOf(tenant.owner().getUser()),
                            aBody(identifier, "1.1")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.bundleVersion").value("1.1"));

            // Assert: one required row holds the newer version, with an audit row for each registration.
            DevicePackage stored = devicePackageRepository
                    .findByOrganizationIdAndIdentifier(tenant.organization().getId(), identifier).orElseThrow();
            assertEquals("1.1", stored.getBundleVersion());
            assertTrue(stored.isRequired());
            assertEquals(2L, count(AUDIT_ROWS, tenant.id(), "DEVICE_PACKAGE_SAVED", stored.getId()));
        }

        @Test
        @DisplayName("An ADMIN gets 403 and nothing is stored")
        void admin_isForbidden() throws Exception {
            // Arrange: an organization and an app it has not registered yet.
            Tenant tenant = newTenant();
            String identifier = "com.example.app" + uniqueSuffix();

            // Act and Assert: the admin registers the app and is refused.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH), jwtOf(tenant.admin().getUser()),
                            aBody(identifier, "1.0")))
                    .andExpect(status().isForbidden());
            // Assert: no package is stored for the app.
            assertTrue(devicePackageRepository
                    .findByOrganizationIdAndIdentifier(tenant.organization().getId(), identifier).isEmpty());
        }
    }

    @Nested
    @DisplayName("Listing the required apps")
    class ListRequiredApps {

        @Test
        @DisplayName("An admin sees the required apps of the organization only")
        void admin_seesOwnRequiredApps() throws Exception {
            // Arrange: one required app, one no longer required, and one of another organization.
            Tenant tenant = newTenant();
            DevicePackage required = aRequiredPackage(tenant);
            DevicePackage dropped = aRequiredPackage(tenant);
            dropped.setRequired(false);
            devicePackageRepository.saveAndFlush(dropped);
            aRequiredPackage(newTenant());

            // Act and Assert: the admin lists the apps and gets only the one the organization still requires.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(PATH), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(required.getId().toString()));
        }

        @Test
        @DisplayName("A MEMBER gets 403")
        void member_isForbidden() throws Exception {
            // Arrange: an organization.
            Tenant tenant = newTenant();

            // Act and Assert: a member asks for the list and is refused.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(PATH), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("Stopping to require an app")
    class StopRequiringApp {

        @Test
        @DisplayName("An owner stops requiring an app; the row stays, and a second call answers 404")
        void owner_stopsRequiring() throws Exception {
            // Arrange: the organization requires an app.
            Tenant tenant = newTenant();
            DevicePackage required = aRequiredPackage(tenant);

            // Act: the app is dropped, then dropped again.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.delete(PATH + "/" + required.getId()),
                            jwtOf(tenant.owner().getUser()), null))
                    .andExpect(status().isOk());
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.delete(PATH + "/" + required.getId()),
                            jwtOf(tenant.owner().getUser()), null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_006"));

            // Assert: the row is kept without the flag, and only the first call is audited.
            assertFalse(devicePackageRepository.findById(required.getId()).orElseThrow().isRequired());
            assertEquals(1L, count(AUDIT_ROWS, tenant.id(), "DEVICE_PACKAGE_NOT_REQUIRED", required.getId()));
        }

        @Test
        @DisplayName("An app of another organization answers 404 and stays required there")
        void appOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange: an app that another organization requires.
            Tenant tenant = newTenant();
            DevicePackage other = aRequiredPackage(newTenant());

            // Act and Assert: the owner tries to drop it and gets the answer for an unknown app.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.delete(PATH + "/" + other.getId()),
                            jwtOf(tenant.owner().getUser()), null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_006"));
            // Assert: the other organization still requires it.
            assertTrue(devicePackageRepository.findById(other.getId()).orElseThrow().isRequired());
        }

        @Test
        @DisplayName("An ADMIN gets 403 and the app stays required")
        void admin_isForbidden() throws Exception {
            // Arrange: the organization requires an app.
            Tenant tenant = newTenant();
            DevicePackage required = aRequiredPackage(tenant);

            // Act and Assert: the admin tries to drop it and is refused.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.delete(PATH + "/" + required.getId()),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isForbidden());
            // Assert: the app is still required.
            assertTrue(devicePackageRepository.findById(required.getId()).orElseThrow().isRequired());
        }
    }
}
