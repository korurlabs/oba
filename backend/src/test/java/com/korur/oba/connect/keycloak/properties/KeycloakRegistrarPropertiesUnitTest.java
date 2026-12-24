package com.korur.oba.connect.keycloak.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

/**
 * Purpose:
 * How the service account of the Korur login is configured, and which Macs it may register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("The service account that registers Macs")
class KeycloakRegistrarPropertiesUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final UUID ORGANIZATION_ID = UUID.randomUUID();

    // Binds the values as Spring binds them from the environment.
    private static KeycloakRegistrarProperties bind(String issuer, String clientId, String clientSecret,
            String organizationIds) {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource(Map.of(
                "oba.integrations.korur-login.issuer", issuer,
                "oba.integrations.korur-login.client-id", clientId,
                "oba.integrations.korur-login.client-secret", clientSecret,
                "oba.integrations.korur-login.organization-ids", organizationIds));
        return new Binder(source).bind("oba.integrations.korur-login",
                Bindable.ofInstance(new KeycloakRegistrarProperties())).get();
    }

    @Nested
    @DisplayName("Naming the missing settings")
    class FindMissingKeys {

        @Test
        @DisplayName("A complete configuration misses nothing")
        void complete_missesNothing() {
            // Act: every value is bound, with two organizations.
            KeycloakRegistrarProperties properties = bind(ISSUER, "ulak-registrar", "test-secret",
                    ORGANIZATION_ID + "," + UUID.randomUUID());

            // Assert: nothing is missing and both organizations are read.
            assertThat(properties.findMissingKeys()).isEmpty();
            assertThat(properties.getOrganizationIds()).hasSize(2);
        }

        @Test
        @DisplayName("Blank values name every key")
        void allBlank_namesEveryKey() {
            // Act: every value is blank, as without the environment variables.
            KeycloakRegistrarProperties properties = bind("", "", "", "");

            // Assert: all four keys are named.
            assertThat(properties.findMissingKeys()).containsExactly("ULAK_LOGIN_REGISTRAR_ISSUER",
                    "ULAK_LOGIN_REGISTRAR_CLIENT_ID", "ULAK_LOGIN_REGISTRAR_CLIENT_SECRET",
                    "ULAK_LOGIN_REGISTRAR_ORGANIZATION_IDS");
        }

        @ParameterizedTest
        @ValueSource(strings = {"http://auth.example.com/realms/staff", "https://auth.example.com/realms/staff/"})
        @DisplayName("An issuer without HTTPS or with a trailing slash counts as missing")
        void unusableIssuer_isNamed(String issuer) {
            // Act: the issuer is not usable, everything else is.
            KeycloakRegistrarProperties properties = bind(issuer, "ulak-registrar", "test-secret",
                    ORGANIZATION_ID.toString());

            // Assert: only the issuer is named.
            assertThat(properties.findMissingKeys()).containsExactly("ULAK_LOGIN_REGISTRAR_ISSUER");
        }
    }

    @Nested
    @DisplayName("Telling a server without the Korur login from a mistake")
    class IsUnused {

        @Test
        @DisplayName("Blank settings are a server without the Korur login")
        void allBlank_isUnused() {
            // Arrange: every value is blank, as without the environment variables.
            KeycloakRegistrarProperties properties = bind("", "", "", "");

            // Act: the configuration is asked whether it is used.
            boolean unused = properties.isUnused();

            // Assert: it is unused.
            assertThat(unused).isTrue();
        }

        @Test
        @DisplayName("A half-set configuration is a mistake, not an unused login")
        void halfSet_isNotUnused() {
            // Arrange: only the client id is set.
            KeycloakRegistrarProperties properties = bind("", "ulak-registrar", "", "");

            // Act: the configuration is asked whether it is used.
            boolean unused = properties.isUnused();

            // Assert: it counts as used, so its missing keys are reported.
            assertThat(unused).isFalse();
        }
    }

    @Nested
    @DisplayName("Deciding which Macs it may register")
    class Serves {

        @Test
        @DisplayName("A named organization at the account's own realm is served")
        void namedOrganizationAtOwnRealm_isServed() {
            // Arrange: one organization is named.
            KeycloakRegistrarProperties properties = bind(ISSUER, "ulak-registrar", "test-secret",
                    ORGANIZATION_ID.toString());

            // Act: the named organization asks at the account's realm.
            boolean served = properties.serves(ORGANIZATION_ID, ISSUER);

            // Assert: it is served.
            assertThat(served).isTrue();
        }

        @Test
        @DisplayName("An organization that is not named is refused, even at the account's own realm")
        void unnamedOrganization_isRefused() {
            // Arrange: one organization is named.
            KeycloakRegistrarProperties properties = bind(ISSUER, "ulak-registrar", "test-secret",
                    ORGANIZATION_ID.toString());

            // Act: another organization on the same server asks at the account's realm.
            boolean served = properties.serves(UUID.randomUUID(), ISSUER);

            // Assert: it is not served.
            assertThat(served).isFalse();
        }

        @Test
        @DisplayName("A named organization at another realm is refused")
        void otherRealm_isRefused() {
            // Arrange: one organization is named.
            KeycloakRegistrarProperties properties = bind(ISSUER, "ulak-registrar", "test-secret",
                    ORGANIZATION_ID.toString());

            // Act: the named organization asks at a realm that is not the account's.
            boolean served = properties.serves(ORGANIZATION_ID, "https://other.example.com/realms/staff");

            // Assert: it is not served.
            assertThat(served).isFalse();
        }

        @Test
        @DisplayName("Without an issuer an organization asking with a blank issuer is not served")
        void noIssuer_blankIssuerAsked_servesNoOne() {
            // Arrange: the organization is named but the issuer is blank, as an unset variable binds.
            KeycloakRegistrarProperties properties = bind("", "ulak-registrar", "test-secret",
                    ORGANIZATION_ID.toString());

            // Act: an organization asks with a blank issuer, which equals the unset one.
            boolean served = properties.serves(ORGANIZATION_ID, "");

            // Assert: it is not served.
            assertThat(served).isFalse();
        }

        @Test
        @DisplayName("Without an issuer an organization asking with no issuer is not served")
        void noIssuer_noIssuerAsked_servesNoOne() {
            // Arrange: the organization is named but the issuer is blank.
            KeycloakRegistrarProperties properties = bind("", "ulak-registrar", "test-secret",
                    ORGANIZATION_ID.toString());

            // Act: an organization asks with no issuer of its own.
            boolean served = properties.serves(ORGANIZATION_ID, null);

            // Assert: it is not served.
            assertThat(served).isFalse();
        }
    }
}
