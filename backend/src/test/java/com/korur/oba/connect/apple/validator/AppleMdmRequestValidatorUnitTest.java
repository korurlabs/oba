package com.korur.oba.connect.apple.validator;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.net.URI;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleMdmRequestValidatorLogConstant;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;

/**
 * Unit tests of the resolution of a device path's Apple connection.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Resolving the Apple connection of a device path")
class AppleMdmRequestValidatorUnitTest {

    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    @Mock
    private LoggingService loggingService;

    private AppleMdmRequestValidator validator;
    private AppleDeviceConnection connection;

    @BeforeEach
    void setUp() {
        validator = aValidator(URI.create("https://mdm.example.com"));
        connection = new AppleDeviceConnection(connectionId, UUID.randomUUID(), false, null, null);
    }

    private AppleMdmRequestValidator aValidator(URI acmeBaseUrl) {
        return new AppleMdmRequestValidator(new ApplePlatformSettings(null, null, acmeBaseUrl),
                appleConnectionQueryService, loggingService);
    }

    @Nested
    @DisplayName("resolveConnection")
    class ResolveConnection {

        @Test
        @DisplayName("A known connection id in the path resolves to its connection")
        void knownConnection_returnsConnection() {
            // Arrange
            when(appleConnectionQueryService.findDeviceConnection(connectionId)).thenReturn(Optional.of(connection));

            // Act
            Optional<AppleDeviceConnection> resolved =
                    validator.resolveConnection("/ulak/mdm/" + connectionId + "/checkin");

            // Assert
            assertEquals(Optional.of(connection), resolved);
        }

        @Test
        @DisplayName("A malformed connection id resolves to nothing and reads no connection")
        void malformedId_returnsEmpty() {
            // Act
            Optional<AppleDeviceConnection> resolved = validator.resolveConnection("/ulak/mdm/not-a-uuid/checkin");

            // Assert
            assertTrue(resolved.isEmpty());
            verify(appleConnectionQueryService, never()).findDeviceConnection(any());
        }

        @Test
        @DisplayName("An unknown connection id resolves to nothing")
        void unknownId_returnsEmpty() {
            // Arrange
            when(appleConnectionQueryService.findDeviceConnection(connectionId)).thenReturn(Optional.empty());

            // Act
            Optional<AppleDeviceConnection> resolved =
                    validator.resolveConnection("/ulak/mdm/" + connectionId + "/checkin");

            // Assert
            assertTrue(resolved.isEmpty());
        }

        @Test
        @DisplayName("Without the public device origin every device path is refused")
        void acmeNotConfigured_returnsEmpty() {
            // Arrange
            AppleMdmRequestValidator unconfigured = aValidator(null);

            // Act
            Optional<AppleDeviceConnection> resolved =
                    unconfigured.resolveConnection("/ulak/mdm/" + connectionId + "/checkin");

            // Assert
            assertTrue(resolved.isEmpty());
            verify(appleConnectionQueryService, never()).findDeviceConnection(any());
        }
    }


    @Nested
    @DisplayName("ensureMessageReadable")
    class EnsureMessageReadable {

        @Test
        @DisplayName("A message that passed the check goes on")
        void readable_passes() {
            // Act and Assert
            assertDoesNotThrow(() -> validator.ensureMessageReadable(true,
                    AppleMdmRequestValidatorLogConstant.REASON_MALFORMED_XML));
        }

        @Test
        @DisplayName("A message that failed a check is refused with the unreadable message code")
        void unreadable_throwsBadRequest() {
            // Act
            BadRequestException refusal = assertThrows(BadRequestException.class,
                    () -> validator.ensureMessageReadable(false, AppleMdmRequestValidatorLogConstant.REASON_MALFORMED_XML));

            // Assert
            assertEquals(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE.getCode(), refusal.getErrorCode());
        }
    }

    @Nested
    @DisplayName("ensureCheckInComplete")
    class EnsureCheckInComplete {

        @Test
        @DisplayName("An Authenticate with topic, serial number and UDID goes on")
        void completeAuthenticate_passes() {
            // Act and Assert
            assertDoesNotThrow(() -> validator.ensureCheckInComplete(DeviceCheckInMessageType.AUTHENTICATE,
                    "com.apple.mgmt.External.topic", "C02TEST", "UDID-1", null, null));
        }

        @Test
        @DisplayName("An Authenticate without a UDID is refused with the unreadable message code")
        void authenticateWithoutUdid_throwsBadRequest() {
            // Act
            BadRequestException refusal = assertThrows(BadRequestException.class,
                    () -> validator.ensureCheckInComplete(DeviceCheckInMessageType.AUTHENTICATE,
                            "com.apple.mgmt.External.topic", "C02TEST", null, null, null));

            // Assert
            assertEquals(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE.getCode(), refusal.getErrorCode());
        }

        @Test
        @DisplayName("A TokenUpdate without its push magic is refused with the unreadable message code")
        void tokenUpdateWithoutMagic_throwsBadRequest() {
            // Act
            BadRequestException refusal = assertThrows(BadRequestException.class,
                    () -> validator.ensureCheckInComplete(DeviceCheckInMessageType.TOKEN_UPDATE,
                            "com.apple.mgmt.External.topic", null, null, "0a0b", null));

            // Assert
            assertEquals(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE.getCode(), refusal.getErrorCode());
        }

        @Test
        @DisplayName("A CheckOut needs no key and goes on")
        void checkOutWithoutKeys_passes() {
            // Act and Assert
            assertDoesNotThrow(() -> validator.ensureCheckInComplete(DeviceCheckInMessageType.CHECK_OUT,
                    null, null, null, null, null));
        }
    }

    @Nested
    @DisplayName("ensureDeclarativeEndpointSupported")
    class EnsureDeclarativeEndpointSupported {

        @Test
        @DisplayName("A DeclarativeManagement for the tokens or declaration-items endpoint goes on")
        void listEndpoint_passes() {
            // Act and Assert
            assertDoesNotThrow(() -> validator.ensureDeclarativeEndpointSupported(
                    DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT, "tokens", null));
            assertDoesNotThrow(() -> validator.ensureDeclarativeEndpointSupported(
                    DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT, "declaration-items", null));
        }

        @Test
        @DisplayName("A DeclarativeManagement for one declaration of a known class goes on")
        void declarationEndpoint_passes() {
            // Act and Assert
            assertDoesNotThrow(() -> validator.ensureDeclarativeEndpointSupported(
                    DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT, "declaration/configuration/com.example.update",
                    null));
            assertDoesNotThrow(() -> validator.ensureDeclarativeEndpointSupported(
                    DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT, "declaration/activation/com.example.activation",
                    null));
        }

        @Test
        @DisplayName("A DeclarativeManagement for status with its report attached goes on")
        void statusWithReport_passes() {
            // Act and Assert
            assertDoesNotThrow(() -> validator.ensureDeclarativeEndpointSupported(
                    DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT, "status", "{}"));
        }

        @Test
        @DisplayName("A status request without its report is refused with 400")
        void statusWithoutReport_throwsBadRequest() {
            // Act
            BadRequestException refusal = assertThrows(BadRequestException.class,
                    () -> validator.ensureDeclarativeEndpointSupported(DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT,
                            "status", null));

            // Assert
            assertEquals(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE.getCode(),
                    refusal.getErrorCode());
        }

        @Test
        @DisplayName("A declaration of an unknown class, or one without an identifier, is refused with 400")
        void malformedDeclarationEndpoint_throwsBadRequest() {
            // Act
            BadRequestException classRefusal = assertThrows(BadRequestException.class,
                    () -> validator.ensureDeclarativeEndpointSupported(DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT,
                            "declaration/profile/com.example.update", null));
            BadRequestException identifierRefusal = assertThrows(BadRequestException.class,
                    () -> validator.ensureDeclarativeEndpointSupported(DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT,
                            "declaration/configuration/", null));

            // Assert
            assertEquals(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE.getCode(),
                    classRefusal.getErrorCode());
            assertEquals(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE.getCode(),
                    identifierRefusal.getErrorCode());
        }

        @Test
        @DisplayName("A DeclarativeManagement for another endpoint, or with no endpoint, is refused with 400")
        void unansweredEndpoint_throwsBadRequest() {
            // Act
            BadRequestException otherRefusal = assertThrows(BadRequestException.class,
                    () -> validator.ensureDeclarativeEndpointSupported(DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT,
                            "assets/com.example.asset", null));
            BadRequestException missingRefusal = assertThrows(BadRequestException.class,
                    () -> validator.ensureDeclarativeEndpointSupported(DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT,
                            null, null));

            // Assert
            assertEquals(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE.getCode(),
                    otherRefusal.getErrorCode());
            assertEquals(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE.getCode(),
                    missingRefusal.getErrorCode());
        }

        @Test
        @DisplayName("Another message type is not checked for an endpoint")
        void otherType_passes() {
            // Act and Assert
            assertDoesNotThrow(() -> validator.ensureDeclarativeEndpointSupported(
                    DeviceCheckInMessageType.CHECK_OUT, null, null));
        }
    }
}
