package com.korur.oba.connect.keycloak.client;

// 1. Framework-level
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.dto.MacRegistrationToken;
import com.korur.oba.connect.keycloak.properties.KeycloakRegistrarProperties;
import com.korur.oba.connect.keycloak.validator.KeycloakRegistrarValidator;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The two calls that fetch a Mac's registration token, and that no secret of them ever reaches the log.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@DisplayName("Registering Macs at Keycloak")
class KeycloakRegistrarClientUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final String TOKEN_URL = ISSUER + "/protocol/openid-connect/token";
    private static final String REGISTRATION_URL = ISSUER + "/platform-sso/registration-tokens";
    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final String CLIENT_SECRET = "test+client/secret";
    private static final String ACCESS_TOKEN = "test-access-token";
    private static final String REGISTRATION_TOKEN = "test-registration-token";
    // The code of a login server that cannot serve any Mac now.
    private static final String UNAVAILABLE_CODE = "KCK_UPS_003";
    // The code of a login server that refused the token of one Mac.
    private static final String MAC_REFUSED_CODE = "KCK_UPS_005";

    private final KeycloakRegistrarProperties properties = new KeycloakRegistrarProperties();
    private final LoggingService loggingService = mock(LoggingService.class);
    private MockRestServiceServer loginServer;
    private KeycloakRegistrarClient client;

    @BeforeEach
    void setUp() {
        properties.setIssuer(ISSUER);
        properties.setClientId("ulak-registrar");
        properties.setClientSecret(CLIENT_SECRET);
        properties.setOrganizationIds(Set.of(ORGANIZATION_ID));
        RestClient.Builder builder = RestClient.builder();
        loginServer = MockRestServiceServer.bindTo(builder).build();
        KeycloakRegistrarValidator validator = new KeycloakRegistrarValidator(properties,
                Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC), loggingService);
        client = new KeycloakRegistrarClient(builder.build(), JsonMapper.builder().build(), properties, validator,
                loggingService);
    }

    private MacRegistrationToken requestToken(UUID organizationId) {
        return client.requestRegistrationToken(organizationId, ISSUER, "C02TESTSERIAL", "UUID-1");
    }

    private void answerAccessToken() {
        loginServer.expect(requestTo(TOKEN_URL)).andRespond(withSuccess(
                "{\"access_token\":\"" + ACCESS_TOKEN + "\",\"expires_in\":60}", MediaType.APPLICATION_JSON));
    }

    private void assertNoSecretLogged() {
        for (Invocation call : Mockito.mockingDetails(loggingService).getInvocations()) {
            assertThat(Arrays.deepToString(call.getArguments())).doesNotContain(CLIENT_SECRET, ACCESS_TOKEN,
                    REGISTRATION_TOKEN, "C02TESTSERIAL", "UUID-1", ORGANIZATION_ID.toString());
        }
    }

    @Nested
    @DisplayName("Requesting the registration token of a Mac")
    class RequestRegistrationToken {

        @Test
        @DisplayName("The service account signs in and asks for the token of exactly this Mac")
        void configuredAccount_getsTheTokenOfTheMac() {
            // Arrange: the login server expects the encoded credentials, then the Mac's attested identity.
            String credentials = Base64.getEncoder().encodeToString(
                    "ulak-registrar:test%2Bclient%2Fsecret".getBytes(StandardCharsets.UTF_8));
            loginServer.expect(requestTo(TOKEN_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Basic " + credentials))
                    .andExpect(content().string("grant_type=client_credentials"))
                    .andRespond(withSuccess("{\"access_token\":\"" + ACCESS_TOKEN + "\"}",
                            MediaType.APPLICATION_JSON));
            loginServer.expect(requestTo(REGISTRATION_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer " + ACCESS_TOKEN))
                    .andExpect(content().json("{\"serialNumber\":\"C02TESTSERIAL\",\"hardwareUuid\":\"UUID-1\"}"))
                    .andRespond(withSuccess("{\"token\":\"" + REGISTRATION_TOKEN
                            + "\",\"expiresAt\":\"2026-12-23T10:00:00Z\"}", MediaType.APPLICATION_JSON));

            // Act: the token is requested.
            MacRegistrationToken token = requestToken(ORGANIZATION_ID);

            // Assert: the token and its expiry are answered, and neither text form nor log shows a secret.
            loginServer.verify();
            assertThat(token.token()).isEqualTo(REGISTRATION_TOKEN);
            assertThat(token.expiresAt()).isEqualTo(Instant.parse("2026-12-23T10:00:00Z"));
            assertThat(token.toString()).doesNotContain(REGISTRATION_TOKEN);
            assertNoSecretLogged();
        }

        @ParameterizedTest
        @ValueSource(strings = {"{\"token\":\"\",\"expiresAt\":\"2026-12-23T10:00:00Z\"}",
                "{\"token\":\"test-registration-token\"}",
                "{\"token\":\"test-registration-token\",\"expiresAt\":\"2026-12-22T09:59:59Z\"}",
                "{\"token\":\"test-registration-token\",\"expiresAt\":\"soon\"}", "test-registration-token", "null"})
        @DisplayName("An answer without a token or a future expiry is refused and its content is not logged")
        void unusableAnswer_isRefused(String answer) {
            // Arrange: the login server answers something unusable.
            answerAccessToken();
            loginServer.expect(requestTo(REGISTRATION_URL))
                    .andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));

            // Act and Assert: the request fails as unreadable.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_004");
            assertNoSecretLogged();
        }

        @Test
        @DisplayName("An answer larger than any real one is refused")
        void oversizedAnswer_isRefused() {
            // Arrange: the sign-in answer exceeds the limit.
            loginServer.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("x".repeat(64 * 1024 + 1),
                    MediaType.APPLICATION_JSON));

            // Act and Assert: the request fails as unreadable.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_004");
        }

        @Test
        @DisplayName("A refused sign-in is reported as unavailable and no token is asked for")
        void refusedSignIn_isReported() {
            // Arrange: the client secret is wrong.
            loginServer.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                    .contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"" + CLIENT_SECRET + "\"}"));

            // Act and Assert: the request fails and the answer is not logged.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_003");
            loginServer.verify();
            assertNoSecretLogged();
        }

        @Test
        @DisplayName("A 400 for the token of one Mac is reported as a refused Mac")
        void refusedMacIdentity_isReportedAsRefusedMac() {
            // Arrange: the service account signs in, then the login extension refuses this Mac's identity.
            answerAccessToken();
            loginServer.expect(requestTo(REGISTRATION_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

            // Act and Assert: the request fails with the code of a refused Mac.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", MAC_REFUSED_CODE);
        }

        @ParameterizedTest
        @EnumSource(value = HttpStatus.class, names = {"UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND", "TOO_MANY_REQUESTS"})
        @DisplayName("A refused access token, a missing role, a realm without the extension or a rate limit on the "
                + "token request is reported as unavailable")
        void refusedServiceAccountOnMacToken_isReportedAsUnavailable(HttpStatus status) {
            // Arrange: the service account signs in, then the token request is refused for every Mac.
            answerAccessToken();
            loginServer.expect(requestTo(REGISTRATION_URL)).andRespond(withStatus(status));

            // Act and Assert: the request fails as unavailable, so the caller stops instead of trying more Macs.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", UNAVAILABLE_CODE);
        }

        @Test
        @DisplayName("A 5xx for the token of one Mac is reported as unavailable")
        void serverErrorOnMacToken_isReportedAsUnavailable() {
            // Arrange: the service account signs in, then the login server fails on the token request.
            answerAccessToken();
            loginServer.expect(requestTo(REGISTRATION_URL))
                    .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

            // Act and Assert: the request fails as unavailable.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", UNAVAILABLE_CODE);
        }

        @Test
        @DisplayName("A connection failure on the token of one Mac is reported as unavailable")
        void connectionFailureOnMacToken_isReportedAsUnavailable() {
            // Arrange: the service account signs in, then the connection fails on the token request.
            answerAccessToken();
            loginServer.expect(requestTo(REGISTRATION_URL))
                    .andRespond(withException(new IOException("connection reset")));

            // Act and Assert: the request fails as unavailable.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", UNAVAILABLE_CODE);
        }

        @Test
        @DisplayName("A redirect is refused like any other status, so no secret leaves the realm")
        void redirect_isRefused() {
            // Arrange: the token endpoint redirects elsewhere.
            loginServer.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.FOUND)
                    .header("Location", "https://elsewhere.example.com"));

            // Act and Assert: the request fails.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(BadGatewayException.class);
            loginServer.verify();
        }

        @Test
        @DisplayName("A login server that cannot be reached is reported as unavailable")
        void unreachableServer_isReported() {
            // Arrange: the connection fails.
            loginServer.expect(requestTo(TOKEN_URL)).andRespond(withException(new IOException("connection reset")));

            // Act and Assert: the request fails.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_003");
        }

        @Test
        @DisplayName("An organization that is not allowed gets no token and no call is made")
        void organizationNotAllowed_isRefused() {
            // Arrange: an organization the operator did not name.
            UUID otherOrganizationId = UUID.randomUUID();

            // Act and Assert: it is refused before any call, and the log does not name it.
            assertThatThrownBy(() -> requestToken(otherOrganizationId))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_002");
            loginServer.verify();
            for (Invocation call : Mockito.mockingDetails(loggingService).getInvocations()) {
                assertThat(Arrays.deepToString(call.getArguments())).doesNotContain(otherOrganizationId.toString());
            }
        }

        @Test
        @DisplayName("Another realm than the account's own gets no token and no call is made")
        void otherRealm_isRefused() {
            // Act and Assert: an issuer an organization typed in is refused before any call.
            assertThatThrownBy(() -> client.requestRegistrationToken(ORGANIZATION_ID,
                    "https://evil.example.com/realms/staff", "C02TESTSERIAL", "UUID-1"))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_002");
            loginServer.verify();
        }

        @Test
        @DisplayName("Without the client secret nothing is sent")
        void missingSecret_failsClearly() {
            // Arrange: the operator has not set the secret.
            properties.setClientSecret(" ");

            // Act and Assert: the request fails as not configured, before any call.
            assertThatThrownBy(() -> requestToken(ORGANIZATION_ID))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "KCK_UPS_001");
            loginServer.verify();
        }
    }

    @Nested
    @DisplayName("Telling whether Macs of an organization may be registered")
    class CanRegister {

        @Test
        @DisplayName("A named organization at the account's realm may register its Macs")
        void namedOrganization_mayRegister() {
            // Act: the operator named this organization and realm.
            boolean registrationAllowed = client.canRegister(ORGANIZATION_ID, ISSUER);

            // Assert: registration is allowed.
            assertThat(registrationAllowed).isTrue();
        }

        @Test
        @DisplayName("Another organization may not register its Macs")
        void otherOrganization_mayNotRegister() {
            // Act: the organization is not named.
            boolean registrationAllowed = client.canRegister(UUID.randomUUID(), ISSUER);

            // Assert: registration is refused.
            assertThat(registrationAllowed).isFalse();
        }

        @Test
        @DisplayName("A half-set configuration lets no organization register")
        void missingSecret_mayNotRegister() {
            // Arrange: the operator has not set the secret.
            properties.setClientSecret("");

            // Act: the named organization asks.
            boolean registrationAllowed = client.canRegister(ORGANIZATION_ID, ISSUER);

            // Assert: registration is refused.
            assertThat(registrationAllowed).isFalse();
        }
    }
}
