package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.validator.DeviceDeclarationValidator;

/**
 * Unit tests of storing a declaration: a new or changed one gets a new server token, an unchanged one
 * keeps its token.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Storing a device declaration")
class DeviceDeclarationServiceImplUnitTest {

    private static final String IDENTIFIER = "com.korur.ulak.update";
    private static final String TYPE = "com.apple.configuration.softwareupdate.enforcement.specific";
    private static final String OLD_TOKEN = "token-before-the-change";

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceDeclarationRepository deviceDeclarationRepository;

    @Mock
    private DeviceDeclarationValidator deviceDeclarationValidator;

    @Mock
    private LoggingService loggingService;

    private DeviceDeclarationServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceDeclarationServiceImpl(deviceDeclarationRepository, deviceDeclarationValidator,
                JsonMapper.builder().build(), loggingService);
    }

    private DeviceDeclaration stored(Map<String, Object> payload) {
        return DeviceDeclaration.builder()
                .organizationId(organizationId)
                .identifier(IDENTIFIER)
                .type(TYPE)
                .payload(payload)
                .serverToken(OLD_TOKEN)
                .build();
    }

    @Nested
    @DisplayName("saveDeclaration")
    class SaveDeclaration {

        @Test
        @DisplayName("A new declaration is stored for the organization with a server token")
        void newDeclaration_isStoredWithToken() {
            // Arrange
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, IDENTIFIER))
                    .thenReturn(Optional.empty());

            // Act
            boolean changed = service.saveDeclaration(organizationId, IDENTIFIER, TYPE,
                    Map.of("TargetOSVersion", "15.2"));

            // Assert
            assertTrue(changed);
            ArgumentCaptor<DeviceDeclaration> saved = ArgumentCaptor.forClass(DeviceDeclaration.class);
            verify(deviceDeclarationRepository).save(saved.capture());
            assertEquals(organizationId, saved.getValue().getOrganizationId());
            assertEquals(IDENTIFIER, saved.getValue().getIdentifier());
            assertEquals(TYPE, saved.getValue().getType());
            assertEquals(Map.of("TargetOSVersion", "15.2"), saved.getValue().getPayload());
            assertNotNull(saved.getValue().getServerToken());
        }

        @Test
        @DisplayName("A changed payload gets a new server token, which bumps the sync token")
        void changedPayload_getsNewToken() {
            // Arrange
            DeviceDeclaration declaration = stored(Map.of("TargetOSVersion", "15.1"));
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, IDENTIFIER))
                    .thenReturn(Optional.of(declaration));

            // Act
            boolean changed = service.saveDeclaration(organizationId, IDENTIFIER, TYPE,
                    Map.of("TargetOSVersion", "15.2"));

            // Assert
            assertTrue(changed);
            verify(deviceDeclarationRepository).save(declaration);
            assertNotEquals(OLD_TOKEN, declaration.getServerToken());
            assertEquals(Map.of("TargetOSVersion", "15.2"), declaration.getPayload());
        }

        @Test
        @DisplayName("An unchanged declaration keeps its server token and is not written")
        void unchangedDeclaration_keepsToken() {
            // Arrange
            DeviceDeclaration declaration = stored(Map.of("TargetOSVersion", "15.2"));
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, IDENTIFIER))
                    .thenReturn(Optional.of(declaration));

            // Act
            boolean changed = service.saveDeclaration(organizationId, IDENTIFIER, TYPE,
                    Map.of("TargetOSVersion", "15.2"));

            // Assert
            assertFalse(changed);
            assertEquals(OLD_TOKEN, declaration.getServerToken());
            verify(deviceDeclarationRepository, never()).save(any(DeviceDeclaration.class));
        }

        @Test
        @DisplayName("A payload whose numbers read back from the column as narrower types keeps its token")
        void sameJsonWithOtherNumberTypes_keepsToken() {
            // Arrange
            Map<String, Object> readBack = new LinkedHashMap<>();
            readBack.put("TargetOSVersion", "15.2");
            readBack.put("DeferralDays", Integer.valueOf(7));
            DeviceDeclaration declaration = stored(readBack);
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, IDENTIFIER))
                    .thenReturn(Optional.of(declaration));
            Map<String, Object> saved = new LinkedHashMap<>();
            saved.put("DeferralDays", Long.valueOf(7L));
            saved.put("TargetOSVersion", "15.2");

            // Act
            boolean changed = service.saveDeclaration(organizationId, IDENTIFIER, TYPE, saved);

            // Assert
            assertFalse(changed);
            assertEquals(OLD_TOKEN, declaration.getServerToken());
            verify(deviceDeclarationRepository, never()).save(any(DeviceDeclaration.class));
        }

        @Test
        @DisplayName("A type of no known declaration class is refused before anything is read or stored")
        void unknownClass_isRefused() {
            // Arrange
            String type = "com.example.configuration.update";
            doThrow(new ValidationException(ExceptionDomainDeviceError.VAL_DECLARATION_CLASS_UNKNOWN))
                    .when(deviceDeclarationValidator).ensureKnownDeclarationClass(type);

            // Act and Assert
            assertThrows(ValidationException.class, () -> service.saveDeclaration(organizationId, IDENTIFIER, type,
                    Map.of("TargetOSVersion", "15.2")));
            verify(deviceDeclarationRepository, never()).findByOrganizationIdAndIdentifier(any(), any());
            verify(deviceDeclarationRepository, never()).save(any(DeviceDeclaration.class));
        }

        @Test
        @DisplayName("A changed enforcement keeps its deadline start day beside the payload, out of it")
        void changedEnforcement_storesDeadlineStartDay() {
            // Arrange
            DeviceDeclaration declaration = stored(Map.of("TargetOSVersion", "15.1"));
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, IDENTIFIER))
                    .thenReturn(Optional.of(declaration));

            // Act
            boolean changed = service.saveDeclaration(organizationId, IDENTIFIER, TYPE,
                    Map.of("TargetOSVersion", "15.2"), LocalDate.parse("2026-12-22"));

            // Assert
            assertTrue(changed);
            verify(deviceDeclarationRepository).save(declaration);
            assertEquals(LocalDate.parse("2026-12-22"), declaration.getDeadlineStartDay());
            assertEquals(Map.of("TargetOSVersion", "15.2"), declaration.getPayload());
        }
    }
}
