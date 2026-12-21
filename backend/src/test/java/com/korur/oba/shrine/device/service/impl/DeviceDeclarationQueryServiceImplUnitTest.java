package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;

/**
 * Unit tests of reading the declarations: the sync tokens derived from them.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the device declarations")
class DeviceDeclarationQueryServiceImplUnitTest {

    private static final Instant EARLIER = Instant.parse("2026-12-20T08:00:00.123Z");
    private static final Instant LATER = Instant.parse("2026-12-21T09:30:15.456Z");

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceDeclarationRepository deviceDeclarationRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceDeclarationQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceDeclarationQueryServiceImpl(deviceDeclarationRepository, loggingService);
    }

    private DeviceDeclaration declaration(String identifier, String type, String serverToken, Instant updatedAt) {
        DeviceDeclaration declaration = DeviceDeclaration.builder()
                .organizationId(organizationId)
                .identifier(identifier)
                .type(type)
                .payload(Map.of())
                .serverToken(serverToken)
                .updatedAt(updatedAt)
                .build();
        return declaration;
    }

    private List<DeviceDeclaration> twoDeclarations(String updateToken) {
        return List.of(
                declaration("com.korur.ulak.activation", "com.apple.activation.simple", "token-a", EARLIER),
                declaration("com.korur.ulak.update", "com.apple.configuration.softwareupdate.enforcement.specific",
                        updateToken, LATER));
    }

    @Nested
    @DisplayName("getSyncTokens")
    class GetSyncTokens {

        @Test
        @DisplayName("A new server token on any declaration changes the declarations token")
        void changedServerToken_changesDeclarationsToken() {
            // Arrange
            when(deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId))
                    .thenReturn(twoDeclarations("token-b"), twoDeclarations("token-c"));

            // Act
            DeviceSyncTokens before = service.getSyncTokens(organizationId);
            DeviceSyncTokens after = service.getSyncTokens(organizationId);

            // Assert
            assertNotEquals(before.declarationsToken(), after.declarationsToken());
            assertEquals(LATER, after.timestamp());
        }

        @Test
        @DisplayName("The same declarations always give the same declarations token")
        void sameDeclarations_giveSameToken() {
            // Arrange
            when(deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId))
                    .thenReturn(twoDeclarations("token-b"), twoDeclarations("token-b"));

            // Act
            DeviceSyncTokens first = service.getSyncTokens(organizationId);
            DeviceSyncTokens second = service.getSyncTokens(organizationId);

            // Assert
            assertEquals(first, second);
        }

        @Test
        @DisplayName("An organization without declarations has a token and the epoch as timestamp")
        void noDeclarations_giveEpoch() {
            // Arrange
            when(deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId))
                    .thenReturn(List.of(), twoDeclarations("token-b"));

            // Act
            DeviceSyncTokens empty = service.getSyncTokens(organizationId);
            DeviceSyncTokens filled = service.getSyncTokens(organizationId);

            // Assert
            assertEquals(Instant.EPOCH, empty.timestamp());
            assertEquals(64, empty.declarationsToken().length());
            assertNotEquals(empty.declarationsToken(), filled.declarationsToken());
        }
    }
}
