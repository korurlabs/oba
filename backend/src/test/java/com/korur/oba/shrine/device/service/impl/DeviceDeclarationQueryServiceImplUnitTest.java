package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.GoneException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.mapper.DeviceDeclarationMapper;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.validator.DeviceCheckInValidator;

/**
 * Unit tests of reading the declarations: the sync tokens derived from them and the answers to a Mac's
 * DeclarativeManagement check-in.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the device declarations")
class DeviceDeclarationQueryServiceImplUnitTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Instant EARLIER = Instant.parse("2026-12-20T08:00:00.123Z");
    private static final Instant LATER = Instant.parse("2026-12-21T09:30:15.456Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();
    private final UUID enrollmentId = UUID.randomUUID();
    private final UlakDevicePrincipal principal =
            new UlakDevicePrincipal(organizationId, UUID.randomUUID(), deviceId, enrollmentId);

    @Mock
    private DeviceDeclarationRepository deviceDeclarationRepository;

    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceDeclarationQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceDeclarationQueryServiceImpl(deviceDeclarationRepository, deviceEnrollmentRepository,
                new DeviceCheckInValidator(loggingService), new DeviceDeclarationMapper(), JSON, loggingService);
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

    private DeviceEnrollment enrollment(DeviceEnrollmentStatus status) {
        DeviceEnrollment enrollment = DeviceEnrollment.builder()
                .organizationId(organizationId)
                .deviceId(deviceId)
                .status(status)
                .build();
        enrollment.setId(enrollmentId);
        return enrollment;
    }

    private DeviceCheckInMessage declarativeManagement(String endpoint, boolean userChannel) {
        return new DeviceCheckInMessage(DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT, null, null, null, null,
                null, null, null, null, null, false, userChannel, endpoint);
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

    @Nested
    @DisplayName("answerDeclarativeManagement")
    class AnswerDeclarativeManagement {

        @Test
        @DisplayName("The tokens endpoint answers Apple's SyncTokens with an RFC 3339 timestamp in UTC")
        void tokensEndpoint_returnsSyncTokens() {
            // Arrange
            when(deviceEnrollmentRepository.findByIdAndOrganizationId(enrollmentId, organizationId))
                    .thenReturn(Optional.of(enrollment(DeviceEnrollmentStatus.ACTIVE)));
            when(deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId))
                    .thenReturn(twoDeclarations("token-b"));
            String expectedToken = service.getSyncTokens(organizationId).declarationsToken();

            // Act
            JsonNode body = JSON.readTree(service.answerDeclarativeManagement(principal,
                    declarativeManagement("tokens", false)));

            // Assert
            assertEquals(expectedToken, body.path("SyncTokens").path("DeclarationsToken").asString());
            assertEquals("2026-12-21T09:30:15Z", body.path("SyncTokens").path("Timestamp").asString());
        }

        @Test
        @DisplayName("The declaration-items endpoint lists each declaration under its class, with all four lists")
        void declarationItemsEndpoint_returnsListsByClass() {
            // Arrange
            when(deviceEnrollmentRepository.findByIdAndOrganizationId(enrollmentId, organizationId))
                    .thenReturn(Optional.of(enrollment(DeviceEnrollmentStatus.ACTIVE)));
            when(deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId))
                    .thenReturn(twoDeclarations("token-b"));
            String expectedToken = service.getSyncTokens(organizationId).declarationsToken();

            // Act
            JsonNode body = JSON.readTree(service.answerDeclarativeManagement(principal,
                    declarativeManagement("declaration-items", false)));

            // Assert
            JsonNode declarations = body.path("Declarations");
            assertEquals("com.korur.ulak.activation",
                    declarations.path("Activations").get(0).path("Identifier").asString());
            assertEquals("token-a", declarations.path("Activations").get(0).path("ServerToken").asString());
            assertEquals("com.korur.ulak.update",
                    declarations.path("Configurations").get(0).path("Identifier").asString());
            assertEquals("token-b", declarations.path("Configurations").get(0).path("ServerToken").asString());
            assertEquals(0, declarations.path("Assets").size());
            assertEquals(true, declarations.path("Management").isArray());
            assertEquals(expectedToken, body.path("DeclarationsToken").asString());
        }

        @Test
        @DisplayName("A Mac whose enrollment is not ACTIVE is refused with 401 and sees no declaration")
        void enrollmentNotActive_throwsUnauthorized() {
            // Arrange
            when(deviceEnrollmentRepository.findByIdAndOrganizationId(enrollmentId, organizationId))
                    .thenReturn(Optional.of(enrollment(DeviceEnrollmentStatus.AUTHENTICATED)));

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> service.answerDeclarativeManagement(principal,
                    declarativeManagement("tokens", false)));
            verify(deviceDeclarationRepository, never()).findByOrganizationIdOrderByIdentifierAsc(any(UUID.class));
        }

        @Test
        @DisplayName("A declarative management request of a user channel answers 410")
        void userChannel_throwsGone() {
            // Act and Assert
            assertThrows(GoneException.class, () -> service.answerDeclarativeManagement(principal,
                    declarativeManagement("tokens", true)));
            verify(deviceDeclarationRepository, never()).findByOrganizationIdOrderByIdentifierAsc(any(UUID.class));
        }
    }
}
