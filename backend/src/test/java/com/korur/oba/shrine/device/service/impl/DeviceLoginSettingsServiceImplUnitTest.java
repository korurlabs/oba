package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.client.KeycloakRegistrarClient;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.request.DeviceLoginSettingsUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.mapper.DeviceLoginSettingsMapper;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;
import com.korur.oba.shrine.device.validator.DeviceLoginSettingsValidator;
import com.korur.oba.shrine.identity.entity.User;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Saving and removing where the people of an organization sign in on their Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Changing the Mac login settings")
class DeviceLoginSettingsServiceImplUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final String OLD_ISSUER = "https://old.example.com/realms/staff";
    // Not a real team: a placeholder of the right form.
    private static final String TEAM_ID = "TEAMID0000";
    private static final long STORED_VERSION = 3L;

    @Mock
    private DeviceLoginSettingsRepository deviceLoginSettingsRepository;

    @Mock
    private KeycloakRegistrarClient keycloakRegistrarClient;

    @Mock
    private AuditService auditService;

    @Mock
    private AuditLogMapper auditLogMapper;

    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final User owner = User.builder().id(UUID.randomUUID()).build();
    private DeviceLoginSettingsServiceImpl service;

    @BeforeEach
    void setUp() {
        DeviceLoginSettingsValidator validator = new DeviceLoginSettingsValidator(deviceLoginSettingsRepository,
                keycloakRegistrarClient, loggingService);
        service = new DeviceLoginSettingsServiceImpl(deviceLoginSettingsRepository, validator,
                new DeviceLoginSettingsMapper(), auditService, auditLogMapper, loggingService);
    }

    private DeviceLoginSettings storedSettings() {
        return DeviceLoginSettings.builder().id(UUID.randomUUID()).organizationId(organizationId).issuer(OLD_ISSUER)
                .teamId(TEAM_ID).version(STORED_VERSION).build();
    }

    @Nested
    @DisplayName("Saving the settings")
    class SaveSettings {

        @Test
        @DisplayName("A first save with version 0 stores the organization's row and audits it without old values")
        void firstSave_storesAndAudits() {
            // Arrange: the server may register the organization's Macs there, and nothing is stored.
            when(keycloakRegistrarClient.canRegister(organizationId, ISSUER)).thenReturn(true);
            when(deviceLoginSettingsRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());
            when(deviceLoginSettingsRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));

            // Act: the owner saves with version 0, the version of no settings.
            DeviceLoginSettingsResponse response = service.saveSettings(owner, organizationId,
                    new DeviceLoginSettingsUpdateRequest(ISSUER, TEAM_ID, 0L));

            // Assert: the organization's lock comes before the read, both values are stored at version 1 and the
            // audit row has no old values.
            InOrder order = inOrder(deviceLoginSettingsRepository);
            order.verify(deviceLoginSettingsRepository).lockSettings("ulak-login-settings:" + organizationId);
            order.verify(deviceLoginSettingsRepository).findByOrganizationId(organizationId);
            assertThat(response).isEqualTo(new DeviceLoginSettingsResponse(ISSUER, TEAM_ID, 1L));
            verify(auditLogMapper).toRequest(eq(organizationId), eq(owner.getId()),
                    eq("DEVICE_LOGIN_SETTINGS_SAVED"), eq("DeviceLoginSettings"), any(), isNull(),
                    eq(Map.of("issuer", ISSUER, "teamId", TEAM_ID)));
        }

        @Test
        @DisplayName("A later save with the stored version changes the same row and audits the replaced issuer")
        void laterSave_replacesAndAudits() {
            // Arrange: an older issuer is stored.
            DeviceLoginSettings stored = storedSettings();
            when(keycloakRegistrarClient.canRegister(organizationId, ISSUER)).thenReturn(true);
            when(deviceLoginSettingsRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(stored));
            // The flush raises the version, as Hibernate does for a changed row.
            when(deviceLoginSettingsRepository.saveAndFlush(stored)).thenAnswer(call -> {
                stored.setVersion(stored.getVersion() + 1);
                return stored;
            });

            // Act: the owner saves the new issuer.
            DeviceLoginSettingsResponse response = service.saveSettings(owner, organizationId,
                    new DeviceLoginSettingsUpdateRequest(ISSUER, TEAM_ID, STORED_VERSION));

            // Assert: the row holds the new issuer, the response the raised version the next change sends back, and
            // the audit row the old issuer.
            assertThat(stored.getIssuer()).isEqualTo(ISSUER);
            assertThat(response).isEqualTo(new DeviceLoginSettingsResponse(ISSUER, TEAM_ID, STORED_VERSION + 1));
            verify(auditLogMapper).toRequest(organizationId, owner.getId(), "DEVICE_LOGIN_SETTINGS_SAVED",
                    "DeviceLoginSettings", stored.getId(), Map.of("issuer", OLD_ISSUER, "teamId", TEAM_ID),
                    Map.of("issuer", ISSUER, "teamId", TEAM_ID));
        }

        @Test
        @DisplayName("A save from an older copy is refused with DEV_STA_007 and nothing is stored")
        void staleVersion_isRefused() {
            // Arrange: the stored settings moved on since the owner read version 2.
            DeviceLoginSettings stored = storedSettings();
            when(keycloakRegistrarClient.canRegister(organizationId, ISSUER)).thenReturn(true);
            when(deviceLoginSettingsRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(stored));
            DeviceLoginSettingsUpdateRequest request =
                    new DeviceLoginSettingsUpdateRequest(ISSUER, TEAM_ID, STORED_VERSION - 1);

            // Act: the owner saves from the older copy.
            Throwable refusal = catchThrowable(() -> service.saveSettings(owner, organizationId, request));

            // Assert: 409 with the version code; the stored row keeps its issuer and nothing is saved or audited.
            assertThat(refusal).isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "DEV_STA_007");
            assertThat(stored.getIssuer()).isEqualTo(OLD_ISSUER);
            verify(deviceLoginSettingsRepository, never()).saveAndFlush(any());
            verify(auditService, never()).logInCurrentTransaction(any());
        }

        @Test
        @DisplayName("A save with any version other than 0 while nothing is stored is refused")
        void versionWithoutSettings_isRefused() {
            // Arrange: nothing is stored, so only version 0 matches.
            when(keycloakRegistrarClient.canRegister(organizationId, ISSUER)).thenReturn(true);
            when(deviceLoginSettingsRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());
            DeviceLoginSettingsUpdateRequest request = new DeviceLoginSettingsUpdateRequest(ISSUER, TEAM_ID, 1L);

            // Act: the owner saves from a copy of settings that were removed meanwhile.
            Throwable refusal = catchThrowable(() -> service.saveSettings(owner, organizationId, request));

            // Assert: 409 with the version code and nothing is stored.
            assertThat(refusal).isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "DEV_STA_007");
            verify(deviceLoginSettingsRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("An issuer this server may not register Macs at is refused and nothing is stored")
        void issuerNotServed_isRefused() {
            // Arrange: the operator has not allowed the organization at this issuer.
            when(keycloakRegistrarClient.canRegister(organizationId, ISSUER)).thenReturn(false);

            // Act and Assert: the save is refused.
            assertThatThrownBy(() -> service.saveSettings(owner, organizationId,
                    new DeviceLoginSettingsUpdateRequest(ISSUER, TEAM_ID, STORED_VERSION)))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "DEV_STA_006");
            verify(deviceLoginSettingsRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    @DisplayName("Removing the settings")
    class RemoveSettings {

        @Test
        @DisplayName("The row is deleted and the removed values are audited")
        void storedSettings_areRemoved() {
            // Arrange: settings are stored.
            DeviceLoginSettings stored = storedSettings();
            when(deviceLoginSettingsRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(stored));

            // Act: the owner removes them.
            service.removeSettings(owner, organizationId);

            // Assert: the organization's lock comes before the read, the row is gone and the audit row has no
            // new values.
            InOrder order = inOrder(deviceLoginSettingsRepository);
            order.verify(deviceLoginSettingsRepository).lockSettings("ulak-login-settings:" + organizationId);
            order.verify(deviceLoginSettingsRepository).findByOrganizationId(organizationId);
            verify(deviceLoginSettingsRepository).delete(stored);
            verify(auditLogMapper).toRequest(organizationId, owner.getId(), "DEVICE_LOGIN_SETTINGS_REMOVED",
                    "DeviceLoginSettings", stored.getId(), Map.of("issuer", OLD_ISSUER, "teamId", TEAM_ID), null);
        }

        @Test
        @DisplayName("Without settings the removal answers not found")
        void noSettings_isNotFound() {
            // Arrange: nothing is stored.
            when(deviceLoginSettingsRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the removal is refused with 404 and the settings code.
            assertThatThrownBy(() -> service.removeSettings(owner, organizationId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "DEV_NOT_007");
        }
    }
}
