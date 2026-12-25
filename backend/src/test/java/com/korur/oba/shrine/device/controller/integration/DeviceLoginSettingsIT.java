package com.korur.oba.shrine.device.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 4. Internal
import com.korur.oba.connect.keycloak.client.KeycloakRegistrarClient;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs the Mac login settings endpoints against the Flyway-migrated PostgreSQL schema, with the access
 * interceptor, the version check and the audit rows.
 *
 * Bigger picture:
 * The issuer decides which server signs people in on every Mac, so nobody but an OWNER may change it, and a
 * change made from an older copy never overwrites a newer one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@DisplayName("Where people sign in on the managed Macs")
class DeviceLoginSettingsIT extends AbstractTenantIT {

    private static final String PATH = "/device-login-settings";
    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final String OTHER_ISSUER = "https://auth.example.com/realms/contractors";
    // Not a real team: a placeholder of the right form.
    private static final String TEAM_ID = "TEAMID0000";
    private static final String AUDIT_ROWS =
            "SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ?::uuid AND action = ?";

    @MockitoBean
    private KeycloakRegistrarClient keycloakRegistrarClient;

    @Autowired
    private DeviceLoginSettingsRepository deviceLoginSettingsRepository;

    private static String aBody(String issuer, long version) {
        return "{\"issuer\":\"" + issuer + "\",\"teamId\":\"" + TEAM_ID + "\",\"version\":" + version + "}";
    }

    // Stored settings start at version 1, as a first save leaves them.
    private void storeSettings(Tenant tenant) {
        deviceLoginSettingsRepository.saveAndFlush(DeviceLoginSettings.builder()
                .organizationId(tenant.organization().getId()).issuer(ISSUER).teamId(TEAM_ID).build());
    }

    @Nested
    @DisplayName("GET /device-login-settings")
    class GetSettings {

        @Test
        @DisplayName("An ADMIN reads the organization's settings with version 1")
        void admin_readsTheSettings() throws Exception {
            // Arrange: settings are stored.
            Tenant tenant = newTenant();
            storeSettings(tenant);

            // Act and Assert: the stored values come back with the version a change sends back.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(PATH), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.issuer").value(ISSUER))
                    .andExpect(jsonPath("$.data.teamId").value(TEAM_ID))
                    .andExpect(jsonPath("$.data.version").value(1));
        }

        @Test
        @DisplayName("Another organization's settings are not shown")
        void settingsOfAnotherOrganization_areNotFound() throws Exception {
            // Arrange: only another organization has settings.
            Tenant other = newTenant();
            storeSettings(other);
            Tenant tenant = newTenant();

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(PATH), jwtOf(tenant.owner().getUser()), null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_007"));
        }

        @Test
        @DisplayName("A MEMBER is refused with 403")
        void member_isRefused() throws Exception {
            // Arrange: settings are stored.
            Tenant tenant = newTenant();
            storeSettings(tenant);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(PATH), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("PUT /device-login-settings")
    class SaveSettings {

        @Test
        @DisplayName("An OWNER saves with version 0, then with the version the answer gave, and each save is "
                + "audited")
        void owner_savesTwiceWithTheVersionRead() throws Exception {
            // Arrange: the server may register this organization's Macs at both issuers.
            Tenant tenant = newTenant();
            when(keycloakRegistrarClient.canRegister(tenant.organization().getId(), ISSUER)).thenReturn(true);
            when(keycloakRegistrarClient.canRegister(tenant.organization().getId(), OTHER_ISSUER)).thenReturn(true);

            // Act: a first save from no settings, then a second based on the version the first answered.
            MvcResult firstSave = mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH),
                            jwtOf(tenant.owner().getUser()), aBody(ISSUER, 0L)))
                    .andExpect(status().isOk())
                    .andReturn();
            long versionRead = Long.parseLong(read(firstSave, "$.data.version"));
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH), jwtOf(tenant.owner().getUser()),
                            aBody(OTHER_ISSUER, versionRead)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.issuer").value(OTHER_ISSUER))
                    .andExpect(jsonPath("$.data.version").value(versionRead + 1));

            // Assert: one row holds the second issuer, and both saves are audited.
            assertEquals(OTHER_ISSUER, deviceLoginSettingsRepository
                    .findByOrganizationId(tenant.organization().getId()).orElseThrow().getIssuer());
            assertEquals(2L, count(AUDIT_ROWS, tenant.id(), "DEVICE_LOGIN_SETTINGS_SAVED"));
        }

        @Test
        @DisplayName("A save based on an older version answers 409 with DEV_STA_007 and stores nothing")
        void staleVersion_isRefused() throws Exception {
            // Arrange: settings are stored at version 1.
            Tenant tenant = newTenant();
            storeSettings(tenant);
            when(keycloakRegistrarClient.canRegister(tenant.organization().getId(), OTHER_ISSUER)).thenReturn(true);

            // Act and Assert: a save made from no settings is refused.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH), jwtOf(tenant.owner().getUser()),
                            aBody(OTHER_ISSUER, 0L)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_007"));
            assertEquals(ISSUER, deviceLoginSettingsRepository
                    .findByOrganizationId(tenant.organization().getId()).orElseThrow().getIssuer());
            assertEquals(0L, count(AUDIT_ROWS, tenant.id(), "DEVICE_LOGIN_SETTINGS_SAVED"));
        }

        @Test
        @DisplayName("Another organization's settings do not count: a save based on version 1 answers 409 with "
                + "DEV_STA_007 and their row stays as it was")
        void settingsOfAnotherOrganization_doNotCount() throws Exception {
            // Arrange: only another organization has settings, at version 1.
            Tenant other = newTenant();
            storeSettings(other);
            Tenant tenant = newTenant();
            when(keycloakRegistrarClient.canRegister(tenant.organization().getId(), OTHER_ISSUER)).thenReturn(true);

            // Act and Assert: the organization has no settings, so version 1 is not the stored version.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH), jwtOf(tenant.owner().getUser()),
                            aBody(OTHER_ISSUER, 1L)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_007"));
            assertTrue(deviceLoginSettingsRepository.findByOrganizationId(tenant.organization().getId()).isEmpty());
            DeviceLoginSettings otherSettings = deviceLoginSettingsRepository
                    .findByOrganizationId(other.organization().getId()).orElseThrow();
            assertEquals(ISSUER, otherSettings.getIssuer());
            assertEquals(1L, otherSettings.getVersion());
        }

        @Test
        @DisplayName("An issuer this server may not serve for the organization answers 409 with DEV_STA_006")
        void issuerNotServed_isRefused() throws Exception {
            // Arrange: the operator has not set this server up for the organization.
            Tenant tenant = newTenant();
            when(keycloakRegistrarClient.canRegister(tenant.organization().getId(), ISSUER)).thenReturn(false);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH), jwtOf(tenant.owner().getUser()),
                            aBody(ISSUER, 0L)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEV_STA_006"));
            assertTrue(deviceLoginSettingsRepository.findByOrganizationId(tenant.organization().getId()).isEmpty());
        }

        @Test
        @DisplayName("An ADMIN is refused with 403 and nothing is stored")
        void admin_isRefused() throws Exception {
            // Arrange
            Tenant tenant = newTenant();

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH), jwtOf(tenant.admin().getUser()),
                            aBody(ISSUER, 0L)))
                    .andExpect(status().isForbidden());
            assertTrue(deviceLoginSettingsRepository.findByOrganizationId(tenant.organization().getId()).isEmpty());
        }

        @Test
        @DisplayName("An address without HTTPS answers 422")
        void plainAddress_isRefused() throws Exception {
            // Arrange
            Tenant tenant = newTenant();

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.put(PATH), jwtOf(tenant.owner().getUser()),
                            aBody(ISSUER.replace("https://", "http://"), 0L)))
                    .andExpect(status().isUnprocessableEntity());
        }
    }

    @Nested
    @DisplayName("DELETE /device-login-settings")
    class RemoveSettings {

        @Test
        @DisplayName("An OWNER removes the settings, nothing is left to read, and the removal is audited")
        void owner_removesTheSettings() throws Exception {
            // Arrange: settings are stored.
            Tenant tenant = newTenant();
            storeSettings(tenant);

            // Act: the owner removes them.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.delete(PATH), jwtOf(tenant.owner().getUser()), null))
                    .andExpect(status().isOk());

            // Assert: a read answers 404 and the removal is audited.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.get(PATH), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_007"));
            assertEquals(1L, count(AUDIT_ROWS, tenant.id(), "DEVICE_LOGIN_SETTINGS_REMOVED"));
        }

        @Test
        @DisplayName("Another organization's settings are not removed: the removal answers 404 with DEV_NOT_007")
        void settingsOfAnotherOrganization_areNotRemoved() throws Exception {
            // Arrange: only another organization has settings.
            Tenant other = newTenant();
            storeSettings(other);
            Tenant tenant = newTenant();

            // Act and Assert: the organization has nothing to remove, and the other row stays with its values.
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.delete(PATH), jwtOf(tenant.owner().getUser()), null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("DEV_NOT_007"));
            DeviceLoginSettings otherSettings = deviceLoginSettingsRepository
                    .findByOrganizationId(other.organization().getId()).orElseThrow();
            assertEquals(ISSUER, otherSettings.getIssuer());
            assertEquals(1L, otherSettings.getVersion());
            assertEquals(0L, count(AUDIT_ROWS, tenant.id(), "DEVICE_LOGIN_SETTINGS_REMOVED"));
        }

        @Test
        @DisplayName("An ADMIN is refused with 403 and the settings stay")
        void admin_isRefused() throws Exception {
            // Arrange: settings are stored.
            Tenant tenant = newTenant();
            storeSettings(tenant);

            // Act and Assert
            mockMvc.perform(in(tenant, MockMvcRequestBuilders.delete(PATH), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isForbidden());
            assertTrue(deviceLoginSettingsRepository.findByOrganizationId(tenant.organization().getId()).isPresent());
        }
    }
}
