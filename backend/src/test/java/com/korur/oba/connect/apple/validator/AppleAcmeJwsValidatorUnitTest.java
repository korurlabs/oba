package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.RSAKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeJwsVerification;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.enums.AppleAcmeProblemType;
import com.korur.oba.connect.apple.fixture.AppleAcmeJwsTestData;
import com.korur.oba.connect.apple.helper.AppleAcmeUrlHelper;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.service.AppleAcmeAccountService;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
@DisplayName("Verifying the JWS of a signed ACME request")
class AppleAcmeJwsValidatorUnitTest {

    private static final String ORIGIN = "https://api.example.test";
    private static final String NONCE = "nonce-one";

    private final UUID connectionId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();
    private final AppleDeviceConnection openConnection =
            new AppleDeviceConnection(connectionId, organizationId, true, null, null);
    private final AppleAcmeUrlHelper urlHelper =
            new AppleAcmeUrlHelper(new ApplePlatformSettings(null, null, URI.create(ORIGIN)));

    @Mock
    private AppleAcmeAccountService appleAcmeAccountService;

    @Mock
    private AppleAcmeNonceService appleAcmeNonceService;

    @Mock
    private LoggingService loggingService;

    private AppleAcmeJwsValidator validator() {
        return new AppleAcmeJwsValidator(urlHelper, appleAcmeAccountService, appleAcmeNonceService, loggingService);
    }

    private String path(String resource) {
        return "/ulak/acme/" + connectionId + "/" + resource;
    }

    @Nested
    @DisplayName("new-account")
    class NewAccount {

        @Test
        @DisplayName("A request signed by the jwk it carries authenticates without an account id")
        void signedByJwk_authenticates() {
            // Arrange
            ECKey key = AppleAcmeJwsTestData.anEcKey();
            JWSHeader header = AppleAcmeJwsTestData.aJwkHeader(JWSAlgorithm.ES256, key, NONCE,
                    ORIGIN + path("new-account"));
            byte[] body = AppleAcmeJwsTestData.aSignedBody(header, "{\"termsOfServiceAgreed\":true}", key);
            when(appleAcmeNonceService.spendNonce(connectionId, NONCE)).thenReturn(true);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, path("new-account"), body);

            // Assert
            assertThat(verification.principal()).isNotNull();
            assertThat(verification.principal().organizationId()).isEqualTo(organizationId);
            assertThat(verification.principal().accountId()).isNull();
            assertThat(verification.principal().accountKey()).isEqualTo(key.toPublicJWK().toJSONString());
            assertThat(verification.principal().payload()).isEqualTo("{\"termsOfServiceAgreed\":true}");
        }

        @Test
        @DisplayName("An RS256 request is refused even with a 2048-bit key, and its nonce is kept")
        void rs256_refused() {
            // Arrange
            RSAKey key = AppleAcmeJwsTestData.anRsaKey(2048);
            JWSHeader header = AppleAcmeJwsTestData.aJwkHeader(JWSAlgorithm.RS256, key, NONCE,
                    ORIGIN + path("new-account"));
            byte[] body = AppleAcmeJwsTestData.aSignedBody(header, "{}", key);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, path("new-account"), body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.BAD_SIGNATURE_ALGORITHM);
            verify(appleAcmeNonceService, never()).spendNonce(eq(connectionId), anyString());
        }

        @Test
        @DisplayName("A header without a nonce is refused as badNonce")
        void missingNonce_refusedAsBadNonce() {
            // Arrange
            ECKey key = AppleAcmeJwsTestData.anEcKey();
            String headerJson = "{\"alg\":\"ES256\",\"jwk\":" + key.toPublicJWK().toJSONString()
                    + ",\"url\":\"" + ORIGIN + path("new-account") + "\"}";
            byte[] body = AppleAcmeJwsTestData.aSignedBodyWithRawHeader(JWSAlgorithm.ES256, headerJson, "{}", key);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, path("new-account"), body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.BAD_NONCE);
        }

        @Test
        @DisplayName("A header without a url is refused as malformed")
        void missingUrl_refusedAsMalformed() {
            // Arrange
            ECKey key = AppleAcmeJwsTestData.anEcKey();
            String headerJson = "{\"alg\":\"ES256\",\"jwk\":" + key.toPublicJWK().toJSONString()
                    + ",\"nonce\":\"" + NONCE + "\"}";
            byte[] body = AppleAcmeJwsTestData.aSignedBodyWithRawHeader(JWSAlgorithm.ES256, headerJson, "{}", key);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, path("new-account"), body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.MALFORMED);
        }

        @Test
        @DisplayName("A private jwk in the header is refused")
        void privateJwk_refused() {
            // Arrange
            ECKey key = AppleAcmeJwsTestData.anEcKey();
            String headerJson = "{\"alg\":\"ES256\",\"jwk\":" + key.toJSONString() + ",\"nonce\":\"" + NONCE
                    + "\",\"url\":\"" + ORIGIN + path("new-account") + "\"}";
            byte[] body = AppleAcmeJwsTestData.aSignedBodyWithRawHeader(JWSAlgorithm.ES256, headerJson, "{}", key);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, path("new-account"), body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.MALFORMED);
        }

        @Test
        @DisplayName("A kid instead of a jwk is refused")
        void kidOnNewAccount_refused() {
            // Arrange
            ECKey key = AppleAcmeJwsTestData.anEcKey();
            JWSHeader header = AppleAcmeJwsTestData.aKidHeader(JWSAlgorithm.ES256,
                    ORIGIN + path("account/" + UUID.randomUUID()), NONCE, ORIGIN + path("new-account"));
            byte[] body = AppleAcmeJwsTestData.aSignedBody(header, "{}", key);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, path("new-account"), body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.MALFORMED);
        }

        @Test
        @DisplayName("A connection that cannot enroll refuses a new account and keeps the nonce")
        void enrollmentClosed_refused() {
            // Arrange
            AppleDeviceConnection closed = new AppleDeviceConnection(connectionId, organizationId, false, null, null);
            ECKey key = AppleAcmeJwsTestData.anEcKey();
            JWSHeader header = AppleAcmeJwsTestData.aJwkHeader(JWSAlgorithm.ES256, key, NONCE,
                    ORIGIN + path("new-account"));
            byte[] body = AppleAcmeJwsTestData.aSignedBody(header, "{}", key);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(closed, path("new-account"), body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.ENROLLMENT_CLOSED);
            verify(appleAcmeNonceService, never()).spendNonce(eq(connectionId), anyString());
        }
    }

    @Nested
    @DisplayName("Requests of an account")
    class KidRequests {

        private final UUID accountId = UUID.randomUUID();
        private final ECKey key = AppleAcmeJwsTestData.anEcKey();

        private byte[] signedOrderGet(String kid, String url, ECKey signer) {
            JWSHeader header = AppleAcmeJwsTestData.aKidHeader(JWSAlgorithm.ES256, kid, NONCE, url);
            return AppleAcmeJwsTestData.aSignedBody(header, "", signer);
        }

        @Test
        @DisplayName("A request signed by the kid account of this connection authenticates as that account")
        void kidOfConnection_authenticates() {
            // Arrange
            String orderPath = path("order/" + UUID.randomUUID());
            byte[] body = signedOrderGet(ORIGIN + path("account/" + accountId), ORIGIN + orderPath, key);
            when(appleAcmeAccountService.findAccountKey(connectionId, accountId))
                    .thenReturn(Optional.of(key.toPublicJWK().toJSONString()));
            when(appleAcmeNonceService.spendNonce(connectionId, NONCE)).thenReturn(true);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, orderPath, body);

            // Assert
            assertThat(verification.principal()).isNotNull();
            assertThat(verification.principal().accountId()).isEqualTo(accountId);
            assertThat(verification.principal().payload()).isEmpty();
        }

        @Test
        @DisplayName("Scheme and host of the url compare without case")
        void urlCase_ignoredForSchemeAndHost() {
            // Arrange
            String orderPath = path("order/" + UUID.randomUUID());
            byte[] body = signedOrderGet(ORIGIN + path("account/" + accountId),
                    "HTTPS://API.Example.TEST" + orderPath, key);
            when(appleAcmeAccountService.findAccountKey(connectionId, accountId))
                    .thenReturn(Optional.of(key.toPublicJWK().toJSONString()));
            when(appleAcmeNonceService.spendNonce(connectionId, NONCE)).thenReturn(true);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, orderPath, body);

            // Assert
            assertThat(verification.principal()).isNotNull();
        }

        @Test
        @DisplayName("A url of another path is refused as unauthorized")
        void otherUrl_refused() {
            // Arrange
            String orderPath = path("order/" + UUID.randomUUID());
            byte[] body = signedOrderGet(ORIGIN + path("account/" + accountId),
                    ORIGIN + path("order/" + UUID.randomUUID()), key);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, orderPath, body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.URL_MISMATCH);
        }

        @Test
        @DisplayName("An account of another connection is refused")
        void accountOfOtherConnection_refused() {
            // Arrange
            String orderPath = path("order/" + UUID.randomUUID());
            byte[] body = signedOrderGet(ORIGIN + path("account/" + accountId), ORIGIN + orderPath, key);
            when(appleAcmeAccountService.findAccountKey(connectionId, accountId)).thenReturn(Optional.empty());

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, orderPath, body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.ACCOUNT_DOES_NOT_EXIST);
            verify(appleAcmeNonceService, never()).spendNonce(eq(connectionId), anyString());
        }

        @Test
        @DisplayName("A kid naming another connection's path is refused before any lookup")
        void kidOfOtherConnectionPath_refused() {
            // Arrange
            String orderPath = path("order/" + UUID.randomUUID());
            String foreignKid = ORIGIN + "/ulak/acme/" + UUID.randomUUID() + "/account/" + accountId;
            byte[] body = signedOrderGet(foreignKid, ORIGIN + orderPath, key);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, orderPath, body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.ACCOUNT_DOES_NOT_EXIST);
            verify(appleAcmeAccountService, never()).findAccountKey(connectionId, accountId);
        }

        @Test
        @DisplayName("A signature by another key is refused and keeps the nonce")
        void otherSigner_refused() {
            // Arrange
            String orderPath = path("order/" + UUID.randomUUID());
            byte[] body = signedOrderGet(ORIGIN + path("account/" + accountId), ORIGIN + orderPath,
                    AppleAcmeJwsTestData.anEcKey());
            when(appleAcmeAccountService.findAccountKey(connectionId, accountId))
                    .thenReturn(Optional.of(key.toPublicJWK().toJSONString()));

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, orderPath, body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.UNAUTHORIZED);
            verify(appleAcmeNonceService, never()).spendNonce(eq(connectionId), anyString());
        }

        @Test
        @DisplayName("A spent or foreign nonce is refused")
        void nonceNotSpent_refused() {
            // Arrange
            String orderPath = path("order/" + UUID.randomUUID());
            byte[] body = signedOrderGet(ORIGIN + path("account/" + accountId), ORIGIN + orderPath, key);
            when(appleAcmeAccountService.findAccountKey(connectionId, accountId))
                    .thenReturn(Optional.of(key.toPublicJWK().toJSONString()));
            when(appleAcmeNonceService.spendNonce(connectionId, NONCE)).thenReturn(false);

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, orderPath, body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.BAD_NONCE);
        }

        @Test
        @DisplayName("An algorithm outside ES256 and ES384 is refused as badSignatureAlgorithm")
        void otherAlgorithm_refused() {
            // Arrange
            String orderPath = path("order/" + UUID.randomUUID());
            JWSHeader header = AppleAcmeJwsTestData.aKidHeader(JWSAlgorithm.PS256,
                    ORIGIN + path("account/" + accountId), NONCE, ORIGIN + orderPath);
            byte[] body = AppleAcmeJwsTestData.aSignedBody(header, "", AppleAcmeJwsTestData.anRsaKey(2048));

            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, orderPath, body);

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.BAD_SIGNATURE_ALGORITHM);
        }
    }

    @Nested
    @DisplayName("Malformed bodies")
    class Malformed {

        @Test
        @DisplayName("A body that is no JSON is refused")
        void notJson_refused() {
            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, path("new-order"),
                    "not a jws".getBytes(StandardCharsets.UTF_8));

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.MALFORMED);
        }

        @Test
        @DisplayName("A JWS with an unprotected header is refused")
        void unprotectedHeader_refused() {
            // Act
            AppleAcmeJwsVerification verification = validator().authenticate(openConnection, path("new-order"),
                    "{\"protected\":\"e30\",\"header\":{},\"payload\":\"\",\"signature\":\"\"}"
                            .getBytes(StandardCharsets.UTF_8));

            // Assert
            assertThat(verification.refusal()).isEqualTo(AppleAcmeProblemType.MALFORMED);
        }
    }
}
