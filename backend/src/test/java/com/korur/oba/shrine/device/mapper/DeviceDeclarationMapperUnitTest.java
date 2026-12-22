package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceDeclarationSet;
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;
import com.korur.oba.shrine.device.dto.response.DeviceDeclarationItemsResponse;
import com.korur.oba.shrine.device.dto.response.DeviceDeclarationResponse;
import com.korur.oba.shrine.device.dto.response.DeviceDeclarationTokensResponse;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;

/**
 * Purpose:
 * Pins the answers of the declarative management endpoints: every field of the tokens and declaration-items
 * bodies, with each declaration in the list of its own class, and the body of one declaration.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@DisplayName("Building the declarative management answers")
class DeviceDeclarationMapperUnitTest {

    private final DeviceDeclarationMapper mapper = new DeviceDeclarationMapper();

    private final DeviceSyncTokens syncTokens =
            new DeviceSyncTokens("declarations-token-1", Instant.parse("2026-12-21T09:30:15.456Z"));

    private DeviceDeclaration declaration(String identifier, String type, String serverToken) {
        DeviceDeclaration declaration = DeviceDeclaration.builder()
                .organizationId(UUID.randomUUID())
                .identifier(identifier)
                .type(type)
                .payload(Map.of())
                .serverToken(serverToken)
                .build();
        return declaration;
    }

    @Nested
    @DisplayName("toTokensResponse")
    class ToTokensResponse {

        @Test
        @DisplayName("The tokens answer carries the declarations token and the timestamp in whole seconds in UTC")
        void syncTokens_giveTokenAndTimestampInWholeSeconds() {
            // Act
            DeviceDeclarationTokensResponse response = mapper.toTokensResponse(syncTokens);

            // Assert
            assertThat(response.syncTokens().declarationsToken()).isEqualTo("declarations-token-1");
            assertThat(response.syncTokens().timestamp()).isEqualTo("2026-12-21T09:30:15Z");
        }
    }

    @Nested
    @DisplayName("toItemsResponse")
    class ToItemsResponse {

        @Test
        @DisplayName("Each declaration is listed under its own class, with the declarations token of the same rows")
        void oneDeclarationPerClass_listsEachUnderItsClass() {
            // Arrange
            List<DeviceDeclaration> declarations = List.of(
                    declaration("com.korur.ulak.activation", "com.apple.activation.simple", "token-activation"),
                    declaration("com.korur.ulak.asset", "com.apple.asset.credential.scep", "token-asset"),
                    declaration("com.korur.ulak.update", "com.apple.configuration.softwareupdate.enforcement.specific",
                            "token-configuration"),
                    declaration("com.korur.ulak.organization", "com.apple.management.organization-info",
                            "token-management"));

            // Act
            DeviceDeclarationItemsResponse response =
                    mapper.toItemsResponse(new DeviceDeclarationSet(declarations, syncTokens));

            // Assert
            assertThat(response.declarationsToken()).isEqualTo("declarations-token-1");
            assertThat(response.declarations().activations()).containsExactly(
                    new DeviceDeclarationItemsResponse.Item("com.korur.ulak.activation", "token-activation"));
            assertThat(response.declarations().assets()).containsExactly(
                    new DeviceDeclarationItemsResponse.Item("com.korur.ulak.asset", "token-asset"));
            assertThat(response.declarations().configurations()).containsExactly(
                    new DeviceDeclarationItemsResponse.Item("com.korur.ulak.update", "token-configuration"));
            assertThat(response.declarations().management()).containsExactly(
                    new DeviceDeclarationItemsResponse.Item("com.korur.ulak.organization", "token-management"));
        }

        @Test
        @DisplayName("An organization without declarations gets all four lists, each empty")
        void noDeclarations_giveFourEmptyLists() {
            // Act
            DeviceDeclarationItemsResponse response =
                    mapper.toItemsResponse(new DeviceDeclarationSet(List.of(), syncTokens));

            // Assert
            assertThat(response.declarationsToken()).isEqualTo("declarations-token-1");
            assertThat(response.declarations().activations()).isEmpty();
            assertThat(response.declarations().assets()).isEmpty();
            assertThat(response.declarations().configurations()).isEmpty();
            assertThat(response.declarations().management()).isEmpty();
        }
    }

    @Nested
    @DisplayName("toDeclarationResponse")
    class ToDeclarationResponse {

        @Test
        @DisplayName("One declaration carries its type, identifier, server token and payload as stored")
        void declaration_givesEveryField() {
            // Arrange
            DeviceDeclaration update = declaration("com.korur.ulak.update",
                    "com.apple.configuration.softwareupdate.enforcement.specific", "token-b");
            update.setPayload(Map.of("TargetOSVersion", "15.2"));

            // Act
            DeviceDeclarationResponse response = mapper.toDeclarationResponse(update);

            // Assert
            assertThat(response.type()).isEqualTo("com.apple.configuration.softwareupdate.enforcement.specific");
            assertThat(response.identifier()).isEqualTo("com.korur.ulak.update");
            assertThat(response.serverToken()).isEqualTo("token-b");
            assertThat(response.payload()).containsEntry("TargetOSVersion", "15.2");
        }
    }
}
