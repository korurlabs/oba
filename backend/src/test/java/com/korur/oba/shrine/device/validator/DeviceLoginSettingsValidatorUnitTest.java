package com.korur.oba.shrine.device.validator;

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
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * The rules of the Mac login settings: only stored settings can be removed, only an issuer the operator set
 * this server up for can be saved, and only a change based on the stored version goes through.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mac login settings rules")
class DeviceLoginSettingsValidatorUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final String ISSUER = "https://auth.example.com/realms/staff";

    @Mock
    private DeviceLoginSettingsRepository deviceLoginSettingsRepository;

    @Mock
    private KeycloakRegistrarClient keycloakRegistrarClient;

    @Mock
    private LoggingService loggingService;

    private DeviceLoginSettingsValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DeviceLoginSettingsValidator(deviceLoginSettingsRepository, keycloakRegistrarClient,
                loggingService);
    }

    @Nested
    @DisplayName("Checking that the organization has login settings")
    class EnsureSettingsExist {

        @Test
        @DisplayName("The organization's stored settings are returned")
        void storedSettings_areReturned() {
            // Arrange: the organization has settings.
            DeviceLoginSettings stored = DeviceLoginSettings.builder().organizationId(ORGANIZATION_ID).build();
            when(deviceLoginSettingsRepository.findByOrganizationId(ORGANIZATION_ID)).thenReturn(Optional.of(stored));

            // Act: the settings are checked.
            DeviceLoginSettings checked = validator.ensureSettingsExist(ORGANIZATION_ID);

            // Assert: the stored settings come back.
            assertThat(checked).isSameAs(stored);
        }

        @Test
        @DisplayName("An organization without settings is refused with DEV_NOT_007")
        void noSettings_isRefused() {
            // Arrange: the scoped lookup finds nothing.
            when(deviceLoginSettingsRepository.findByOrganizationId(ORGANIZATION_ID)).thenReturn(Optional.empty());

            // Act and Assert: the check refuses with 404 and the settings code.
            assertThatThrownBy(() -> validator.ensureSettingsExist(ORGANIZATION_ID))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_DEVICE_LOGIN_SETTINGS_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("Checking that this server may register the organization's Macs at the issuer")
    class EnsureIssuerServed {

        @Test
        @DisplayName("An issuer the operator set this server up for passes")
        void servedIssuer_passes() {
            // Arrange: the registrar serves the organization at the issuer.
            when(keycloakRegistrarClient.canRegister(ORGANIZATION_ID, ISSUER)).thenReturn(true);

            // Act and Assert: the check passes without a refusal.
            assertThatCode(() -> validator.ensureIssuerServed(ORGANIZATION_ID, ISSUER)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An issuer or organization the operator did not name is refused with DEV_STA_006")
        void issuerNotServed_isRefused() {
            // Arrange: the registrar does not serve the organization at the issuer.
            when(keycloakRegistrarClient.canRegister(ORGANIZATION_ID, ISSUER)).thenReturn(false);

            // Act and Assert: the check refuses with 409 and the issuer code.
            assertThatThrownBy(() -> validator.ensureIssuerServed(ORGANIZATION_ID, ISSUER))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.STA_DEVICE_LOGIN_ISSUER_NOT_SERVED.getCode());
        }
    }

    @Nested
    @DisplayName("Checking that a change is based on the stored version")
    class EnsureVersion {

        @Test
        @DisplayName("The stored version passes")
        void storedVersion_passes() {
            // Arrange: settings stored at version 3.
            Optional<DeviceLoginSettings> stored =
                    Optional.of(DeviceLoginSettings.builder().organizationId(ORGANIZATION_ID).version(3L).build());

            // Act: a change based on version 3 is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureVersion(ORGANIZATION_ID, stored, 3L));

            // Assert: nothing is refused.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("Version 0 passes while the organization has no settings")
        void noSettingsAndZero_passes() {
            // Arrange: nothing is stored.
            Optional<DeviceLoginSettings> stored = Optional.empty();

            // Act: a first save with version 0 is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureVersion(ORGANIZATION_ID, stored, 0L));

            // Assert: nothing is refused.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("An older version is refused with DEV_STA_007")
        void olderVersion_isRefused() {
            // Arrange: settings stored at version 3.
            Optional<DeviceLoginSettings> stored =
                    Optional.of(DeviceLoginSettings.builder().organizationId(ORGANIZATION_ID).version(3L).build());

            // Act: a change based on version 2 is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureVersion(ORGANIZATION_ID, stored, 2L));

            // Assert: 409 with the version code.
            assertThat(refusal).isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode",
                    ExceptionDomainDeviceError.STA_DEVICE_LOGIN_SETTINGS_VERSION_OUTDATED.getCode());
        }

        @Test
        @DisplayName("Version 0 is refused once settings are stored, so a second first save does not overwrite")
        void zeroAfterFirstSave_isRefused() {
            // Arrange: another screen stored the first settings, at version 1.
            Optional<DeviceLoginSettings> stored =
                    Optional.of(DeviceLoginSettings.builder().organizationId(ORGANIZATION_ID).build());

            // Act: a first save from an empty screen is checked.
            Throwable refusal = catchThrowable(() -> validator.ensureVersion(ORGANIZATION_ID, stored, 0L));

            // Assert: 409 with the version code.
            assertThat(refusal).isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode",
                    ExceptionDomainDeviceError.STA_DEVICE_LOGIN_SETTINGS_VERSION_OUTDATED.getCode());
        }
    }
}
