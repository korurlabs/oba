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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.mapper.DeviceDeclarationMapper;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.validator.DeviceDeclarationValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;

/**
 * Unit tests of reading the declarations: the sync tokens derived from them and the answers to a Mac's
 * DeclarativeManagement check-in.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the device declarations")
class DeviceDeclarationQueryServiceImplUnitTest {

    private static final ObjectMapper JSON = new ObjectMapper();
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
        service = new DeviceDeclarationQueryServiceImpl(deviceDeclarationRepository, new DeviceDeclarationMapper(),
                new DeviceDeclarationValidator(loggingService), JSON, loggingService);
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

    private DeviceDeclaration anUpdateActivation(List<String> standardConfigurations) {
        DeviceDeclaration activation = DeviceDeclaration.builder()
                .organizationId(organizationId)
                .identifier("com.korur.ulak.update.activation")
                .type("com.apple.activation.simple")
                .payload(Map.of("StandardConfigurations", standardConfigurations))
                .serverToken("token-b")
                .updatedAt(LATER)
                .build();
        return activation;
    }

    @Nested
    @DisplayName("findAppliedUpdateEnforcement")
    class FindAppliedUpdateEnforcement {

        @Test
        @DisplayName("The stored enforcement counts while the activation names it")
        void enforcementNamedByActivation_isFound() {
            // Arrange: the organization holds the enforcement and an activation that names it.
            DeviceDeclaration enforcement = declaration("com.korur.ulak.update.enforcement",
                    "com.apple.configuration.softwareupdate.enforcement.specific", "token-a", EARLIER);
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                    "com.korur.ulak.update.enforcement")).thenReturn(Optional.of(enforcement));
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                    "com.korur.ulak.update.activation")).thenReturn(Optional.of(anUpdateActivation(List.of(
                            "com.korur.ulak.update.status-subscriptions", "com.korur.ulak.update.enforcement"))));

            // Act: the applied enforcement is looked up.
            Optional<DeviceDeclaration> found = service.findAppliedUpdateEnforcement(organizationId);

            // Assert: it is the stored row.
            assertEquals(Optional.of(enforcement), found);
        }

        @Test
        @DisplayName("A stored enforcement the activation no longer names applies to no Mac and is not found")
        void enforcementLeftOutOfActivation_isEmpty() {
            // Arrange: the old enforcement is still stored, but the activation names only the subscriptions.
            DeviceDeclaration enforcement = declaration("com.korur.ulak.update.enforcement",
                    "com.apple.configuration.softwareupdate.enforcement.specific", "token-a", EARLIER);
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                    "com.korur.ulak.update.enforcement")).thenReturn(Optional.of(enforcement));
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                    "com.korur.ulak.update.activation")).thenReturn(Optional.of(anUpdateActivation(List.of(
                            "com.korur.ulak.update.status-subscriptions"))));

            // Act: the applied enforcement is looked up.
            Optional<DeviceDeclaration> found = service.findAppliedUpdateEnforcement(organizationId);

            // Assert: nothing is found.
            assertEquals(Optional.empty(), found);
        }

        @Test
        @DisplayName("A stored enforcement without an activation applies to no Mac and is not found")
        void enforcementWithoutActivation_isEmpty() {
            // Arrange: the enforcement is stored, but the organization has no activation.
            DeviceDeclaration enforcement = declaration("com.korur.ulak.update.enforcement",
                    "com.apple.configuration.softwareupdate.enforcement.specific", "token-a", EARLIER);
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                    "com.korur.ulak.update.enforcement")).thenReturn(Optional.of(enforcement));
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                    "com.korur.ulak.update.activation")).thenReturn(Optional.empty());

            // Act: the applied enforcement is looked up.
            Optional<DeviceDeclaration> found = service.findAppliedUpdateEnforcement(organizationId);

            // Assert: nothing is found.
            assertEquals(Optional.empty(), found);
        }

        @Test
        @DisplayName("An organization without an enforcement finds none")
        void missingEnforcement_isEmpty() {
            // Arrange: the organization holds no enforcement, though its activation still names one.
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                    "com.korur.ulak.update.enforcement")).thenReturn(Optional.empty());
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                    "com.korur.ulak.update.activation")).thenReturn(Optional.of(anUpdateActivation(List.of(
                            "com.korur.ulak.update.enforcement"))));

            // Act: the applied enforcement is looked up.
            Optional<DeviceDeclaration> found = service.findAppliedUpdateEnforcement(organizationId);

            // Assert: nothing is found.
            assertEquals(Optional.empty(), found);
        }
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
    @DisplayName("buildDeclarativeManagementAnswer")
    class BuildDeclarativeManagementAnswer {

        @Test
        @DisplayName("The tokens endpoint answers Apple's SyncTokens with an RFC 3339 timestamp in UTC")
        void tokensEndpoint_returnsSyncTokens() {
            // Arrange
            when(deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId))
                    .thenReturn(twoDeclarations("token-b"));
            String expectedToken = service.getSyncTokens(organizationId).declarationsToken();

            // Act
            JsonNode body = JSON.readTree(service.buildDeclarativeManagementAnswer(organizationId, "tokens"));

            // Assert
            assertEquals(expectedToken, body.path("SyncTokens").path("DeclarationsToken").asString());
            assertEquals("2026-12-21T09:30:15Z", body.path("SyncTokens").path("Timestamp").asString());
        }

        @Test
        @DisplayName("The declaration-items endpoint lists each declaration under its class, with all four lists")
        void declarationItemsEndpoint_returnsListsByClass() {
            // Arrange
            when(deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId))
                    .thenReturn(twoDeclarations("token-b"));
            String expectedToken = service.getSyncTokens(organizationId).declarationsToken();

            // Act
            JsonNode body = JSON.readTree(service.buildDeclarativeManagementAnswer(organizationId,
                    "declaration-items"));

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
    }

    @Nested
    @DisplayName("buildDeclarationAnswer")
    class BuildDeclarationAnswer {

        private static final String UPDATE_TYPE = "com.apple.configuration.softwareupdate.enforcement.specific";

        @Test
        @DisplayName("A declaration of the organization is answered with its type, identifier, token and payload")
        void knownDeclaration_returnsDeclaration() {
            // Arrange
            DeviceDeclaration update = declaration("com.korur.ulak.update", UPDATE_TYPE, "token-b", LATER);
            update.setPayload(Map.of("TargetOSVersion", "15.2"));
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, "com.korur.ulak.update"))
                    .thenReturn(Optional.of(update));

            // Act
            JsonNode body = JSON.readTree(service.buildDeclarationAnswer(organizationId,
                    "declaration/configuration/com.korur.ulak.update"));

            // Assert
            assertEquals(UPDATE_TYPE, body.path("Type").asString());
            assertEquals("com.korur.ulak.update", body.path("Identifier").asString());
            assertEquals("token-b", body.path("ServerToken").asString());
            assertEquals("15.2", body.path("Payload").path("TargetOSVersion").asString());
        }

        @Test
        @DisplayName("An identifier with a slash is looked up whole")
        void identifierWithSlash_isLookedUpWhole() {
            // Arrange
            DeviceDeclaration update = declaration("com.korur/update", UPDATE_TYPE, "token-b", LATER);
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, "com.korur/update"))
                    .thenReturn(Optional.of(update));

            // Act
            JsonNode body = JSON.readTree(service.buildDeclarationAnswer(organizationId,
                    "declaration/configuration/com.korur/update"));

            // Assert
            assertEquals("com.korur/update", body.path("Identifier").asString());
        }

        @Test
        @DisplayName("A declaration the organization does not have answers 404")
        void unknownDeclaration_throwsNotFound() {
            // Arrange
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, "com.korur.gone"))
                    .thenReturn(Optional.empty());

            // Act
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> service.buildDeclarationAnswer(organizationId, "declaration/configuration/com.korur.gone"));

            // Assert
            assertEquals("DEV_NOT_005", refusal.getErrorCode());
        }

        @Test
        @DisplayName("A declaration asked for under another class answers 404")
        void otherClass_throwsNotFound() {
            // Arrange
            DeviceDeclaration update = declaration("com.korur.ulak.update", UPDATE_TYPE, "token-b", LATER);
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, "com.korur.ulak.update"))
                    .thenReturn(Optional.of(update));

            // Act
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> service.buildDeclarationAnswer(organizationId,
                            "declaration/activation/com.korur.ulak.update"));

            // Assert
            assertEquals("DEV_NOT_005", refusal.getErrorCode());
        }
    }
}
