package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.net.URI;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
@DisplayName("Resolving the Apple connection of an ACME request")
class AppleAcmeRequestValidatorUnitTest {

    private static final ApplePlatformSettings CONFIGURED =
            new ApplePlatformSettings(null, null, URI.create("https://api.example.test"));
    private static final ApplePlatformSettings NOT_CONFIGURED = new ApplePlatformSettings(null, null, null);

    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    @Mock
    private LoggingService loggingService;

    @Nested
    @DisplayName("resolveConnection")
    class ResolveConnection {

        @Test
        @DisplayName("A known connection in the path resolves with its organization")
        void knownConnection_resolves() {
            // Arrange
            AppleDeviceConnection connection = new AppleDeviceConnection(connectionId, UUID.randomUUID(), true);
            when(appleConnectionQueryService.findDeviceConnection(connectionId)).thenReturn(Optional.of(connection));
            AppleAcmeRequestValidator validator =
                    new AppleAcmeRequestValidator(CONFIGURED, appleConnectionQueryService, loggingService);

            // Act
            Optional<AppleDeviceConnection> resolved =
                    validator.resolveConnection("/ulak/acme/" + connectionId + "/directory");

            // Assert
            assertThat(resolved).contains(connection);
        }

        @Test
        @DisplayName("An unknown connection resolves to nothing")
        void unknownConnection_resolvesToNothing() {
            // Arrange
            when(appleConnectionQueryService.findDeviceConnection(connectionId)).thenReturn(Optional.empty());
            AppleAcmeRequestValidator validator =
                    new AppleAcmeRequestValidator(CONFIGURED, appleConnectionQueryService, loggingService);

            // Act
            Optional<AppleDeviceConnection> resolved =
                    validator.resolveConnection("/ulak/acme/" + connectionId + "/new-nonce");

            // Assert
            assertThat(resolved).isEmpty();
        }

        @Test
        @DisplayName("A malformed connection id resolves to nothing without a lookup")
        void malformedConnectionId_resolvesToNothing() {
            // Arrange
            AppleAcmeRequestValidator validator =
                    new AppleAcmeRequestValidator(CONFIGURED, appleConnectionQueryService, loggingService);

            // Act
            Optional<AppleDeviceConnection> resolved = validator.resolveConnection("/ulak/acme/not-a-uuid/directory");

            // Assert
            assertThat(resolved).isEmpty();
            verify(appleConnectionQueryService, never()).findDeviceConnection(any());
        }

        @Test
        @DisplayName("Without the public device origin no connection resolves")
        void acmeNotConfigured_resolvesToNothing() {
            // Arrange
            AppleAcmeRequestValidator validator =
                    new AppleAcmeRequestValidator(NOT_CONFIGURED, appleConnectionQueryService, loggingService);

            // Act
            Optional<AppleDeviceConnection> resolved =
                    validator.resolveConnection("/ulak/acme/" + connectionId + "/directory");

            // Assert
            assertThat(resolved).isEmpty();
            verify(appleConnectionQueryService, never()).findDeviceConnection(any());
        }
    }
}
