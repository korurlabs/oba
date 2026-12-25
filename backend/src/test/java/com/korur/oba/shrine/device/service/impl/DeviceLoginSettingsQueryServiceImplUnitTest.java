package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.client.KeycloakRegistrarClient;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.mapper.DeviceLoginSettingsMapper;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;
import com.korur.oba.shrine.device.validator.DeviceLoginSettingsValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Pins the read of an organization's Mac login settings: its own row with the version a change must send back,
 * and a refusal while it has none.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the Mac login settings")
class DeviceLoginSettingsQueryServiceImplUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    // Not a real team: a placeholder of the right form.
    private static final String TEAM_ID = "TEAMID0000";

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceLoginSettingsRepository deviceLoginSettingsRepository;

    @Mock
    private KeycloakRegistrarClient keycloakRegistrarClient;

    @Mock
    private LoggingService loggingService;

    private DeviceLoginSettingsQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        DeviceLoginSettingsValidator validator = new DeviceLoginSettingsValidator(deviceLoginSettingsRepository,
                keycloakRegistrarClient, loggingService);
        service = new DeviceLoginSettingsQueryServiceImpl(validator, new DeviceLoginSettingsMapper(),
                loggingService);
    }

    @Nested
    @DisplayName("Showing an administrator where people sign in on the Macs")
    class GetSettings {

        @Test
        @DisplayName("The organization's own settings answer with their version, and nothing is written")
        void ownSettings_answerWithTheirVersion() {
            // Arrange: the organization saved its settings three times.
            DeviceLoginSettings storedSettings = DeviceLoginSettings.builder()
                    .id(UUID.randomUUID())
                    .organizationId(organizationId)
                    .issuer(ISSUER)
                    .teamId(TEAM_ID)
                    .version(3L)
                    .build();
            when(deviceLoginSettingsRepository.findByOrganizationId(organizationId))
                    .thenReturn(Optional.of(storedSettings));

            // Act: an administrator reads the settings.
            DeviceLoginSettingsResponse settings = service.getSettings(organizationId);

            // Assert: the stored values come back with the version, and the only call is the scoped read.
            assertThat(settings).isEqualTo(new DeviceLoginSettingsResponse(ISSUER, TEAM_ID, 3L));
            verify(deviceLoginSettingsRepository).findByOrganizationId(organizationId);
            verifyNoMoreInteractions(deviceLoginSettingsRepository);
        }

        @Test
        @DisplayName("An organization without settings, or with only another organization's, is refused with "
                + "DEV_NOT_007")
        void noOwnSettings_isRefusedAsNotFound() {
            // Arrange: the scoped read finds no row for this organization.
            when(deviceLoginSettingsRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the read is refused as not found.
            assertThatThrownBy(() -> service.getSettings(organizationId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_DEVICE_LOGIN_SETTINGS_FOUND.getCode());
        }
    }
}
