package com.korur.oba.connect.keycloak.validator;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.dto.api.KeycloakApiRegistrationTokenResponse;
import com.korur.oba.connect.keycloak.dto.api.KeycloakApiTokenResponse;
import com.korur.oba.connect.keycloak.properties.KeycloakRegistrarProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The checks of the service account's settings and of the login server's answers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Checking a registration token request")
class KeycloakRegistrarValidatorUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

    private final KeycloakRegistrarProperties properties = new KeycloakRegistrarProperties();
    private KeycloakRegistrarValidator validator;

    @BeforeEach
    void setUp() {
        properties.setIssuer(ISSUER);
        properties.setClientId("ulak-registrar");
        properties.setClientSecret("test-secret");
        properties.setOrganizationIds(Set.of(ORGANIZATION_ID));
        validator = new KeycloakRegistrarValidator(properties, Clock.fixed(NOW, ZoneOffset.UTC),
                mock(LoggingService.class));
    }

    @Nested
    @DisplayName("Checking the settings")
    class EnsureConfigured {

        @Test
        @DisplayName("Complete settings pass")
        void completeSettings_pass() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> validator.ensureConfigured()).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A missing client id is refused as not configured")
        void missingClientId_isRefused() {
            // Arrange: the operator has not set the client id.
            properties.setClientId(null);

            // Act and Assert: the check fails with KCK_UPS_001.
            assertThatThrownBy(() -> validator.ensureConfigured())
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_001");
        }
    }

    @Nested
    @DisplayName("Checking the organization and its realm")
    class EnsureServed {

        @Test
        @DisplayName("A named organization at the account's realm passes")
        void namedOrganization_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> validator.ensureServed(ORGANIZATION_ID, ISSUER)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An organization that is not named is refused at the account's realm")
        void unnamedOrganization_isRefused() {
            // Act and Assert: another organization on the same server fails with KCK_UPS_002.
            assertThatThrownBy(() -> validator.ensureServed(UUID.randomUUID(), ISSUER))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_002");
        }

        @Test
        @DisplayName("A named organization at another realm is refused")
        void otherRealm_isRefused() {
            // Act and Assert: the check fails with KCK_UPS_002.
            assertThatThrownBy(() -> validator.ensureServed(ORGANIZATION_ID, "https://other.example.com/realms/x"))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_002");
        }
    }

    @Nested
    @DisplayName("Checking the sign-in answer")
    class EnsureAccessToken {

        @Test
        @DisplayName("An answer with an access token passes")
        void accessTokenPresent_passes() {
            // Arrange: Keycloak sent an access token.
            KeycloakApiTokenResponse signIn = new KeycloakApiTokenResponse("test-access-token");

            // Act and Assert: nothing is thrown.
            assertThatCode(() -> validator.ensureAccessToken(signIn)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An answer without an access token is refused as unreadable")
        void accessTokenBlank_isRefused() {
            // Arrange: Keycloak sent a blank access token.
            KeycloakApiTokenResponse signIn = new KeycloakApiTokenResponse(" ");

            // Act and Assert: the check fails with KCK_UPS_004.
            assertThatThrownBy(() -> validator.ensureAccessToken(signIn))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_004");
        }
    }

    @Nested
    @DisplayName("Checking the registration token answer")
    class EnsureRegistrationToken {

        @Test
        @DisplayName("A token that expires later passes")
        void futureExpiry_passes() {
            // Arrange: the token is good for another day.
            KeycloakApiRegistrationTokenResponse answer = new KeycloakApiRegistrationTokenResponse("test-token",
                    NOW.plusSeconds(86_400));

            // Act and Assert: nothing is thrown.
            assertThatCode(() -> validator.ensureRegistrationToken(answer)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A token that expires now is refused as unreadable")
        void expiryNow_isRefused() {
            // Arrange: the token stops working at this instant.
            KeycloakApiRegistrationTokenResponse answer = new KeycloakApiRegistrationTokenResponse("test-token",
                    NOW);

            // Act and Assert: the check fails with KCK_UPS_004.
            assertThatThrownBy(() -> validator.ensureRegistrationToken(answer))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_004");
        }
    }
}
