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
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.properties.KeycloakRegistrarProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The checks of the service account's settings.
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

    private final KeycloakRegistrarProperties properties = new KeycloakRegistrarProperties();
    private KeycloakRegistrarValidator validator;

    @BeforeEach
    void setUp() {
        properties.setIssuer(ISSUER);
        properties.setClientId("ulak-registrar");
        properties.setClientSecret("test-secret");
        properties.setOrganizationIds(Set.of(ORGANIZATION_ID));
        validator = new KeycloakRegistrarValidator(properties, mock(LoggingService.class));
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
}
