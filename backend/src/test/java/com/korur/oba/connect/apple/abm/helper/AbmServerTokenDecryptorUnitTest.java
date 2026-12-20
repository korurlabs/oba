package com.korur.oba.connect.apple.abm.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockingDetails;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Opens server tokens built at test time the way Apple Business builds them, encrypted to an ABM key
 * pair generated at test time and read back from its PEM as the connection stores it.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Decrypting an ABM server token")
class AbmServerTokenDecryptorUnitTest {

    private static final Instant NOT_AFTER = Instant.now().plus(1825, ChronoUnit.DAYS);
    private static final Credential ABM = AppleCredentialTestData.rsa("Ulak ABM", NOT_AFTER);
    private static final Credential OTHER_ABM = AppleCredentialTestData.rsa("Other ABM", NOT_AFTER);
    private static final String UNREADABLE = "APL_API_005";

    @Mock
    private LoggingService loggingService;

    private AbmServerTokenDecryptor decryptor;
    private PrivateKey abmKey;
    private X509Certificate abmCertificate;

    @BeforeEach
    void setUp() {
        AppleCredentialValidator validator = new AppleCredentialValidator(loggingService);
        decryptor = new AbmServerTokenDecryptor(validator, JsonMapper.builder().build(), loggingService);
        // Read the pair back from its PEM, as the token upload reads the stored connection.
        AppleCredentialHelper credentialHelper = new AppleCredentialHelper(validator, loggingService);
        abmKey = credentialHelper.readPrivateKey(AppleCredentialSource.STORED, "ABM private key", ABM.pkcs8KeyPem());
        abmCertificate = credentialHelper.readCertificate(AppleCredentialSource.STORED, "ABM certificate",
                ABM.certificatePem());
    }

    @Nested
    @DisplayName("Decrypting")
    class Decrypt {

        @Test
        @DisplayName("The .p7m file as Apple Business gives it is decrypted to its five fields")
        void p7mFile_isDecrypted() {
            // Arrange: a token encrypted to the connection's certificate, in its S/MIME file.
            byte[] file = AbmTestData.p7mFile(AbmTestData.envelope(AbmTestData.tokenPart(AbmTestData.TOKEN_JSON),
                    ABM.certificate()));

            // Act: decrypt it.
            AbmServerToken token = decryptor.decrypt(file, abmCertificate, abmKey);

            // Assert: every field is read.
            assertThat(token).isEqualTo(AbmTestData.serverToken());
        }

        @Test
        @DisplayName("Apple's token part, its JSON wrapped at 76 characters inside the values, is decrypted")
        void wrappedJson_isDecrypted() {
            // Arrange: the JSON cut into lines that break inside the secrets, as Apple writes it.
            String wrapped = AbmTestData.appleWrapped(AbmTestData.TOKEN_JSON, "\n", false);
            assertThat(wrapped).doesNotContain(AbmTestData.ACCESS_TOKEN, AbmTestData.ACCESS_SECRET);
            byte[] file = AbmTestData.p7mFile(AbmTestData.envelope(AbmTestData.tokenPart(wrapped), ABM.certificate()));

            // Act: decrypt it.
            AbmServerToken token = decryptor.decrypt(file, abmCertificate, abmKey);

            // Assert: every field is read whole.
            assertThat(token).isEqualTo(AbmTestData.serverToken());
        }

        @Test
        @DisplayName("Apple's token part with BEGIN and END MESSAGE lines around the wrapped JSON is decrypted")
        void markerWrappedJson_isDecrypted() {
            // Arrange: the wrapped JSON between the message marker lines, with CRLF line ends.
            String wrapped = AbmTestData.appleWrapped(AbmTestData.TOKEN_JSON, "\r\n", true);
            byte[] file = AbmTestData.p7mFile(AbmTestData.envelope(AbmTestData.tokenPart(wrapped), ABM.certificate()));

            // Act: decrypt it.
            AbmServerToken token = decryptor.decrypt(file, abmCertificate, abmKey);

            // Assert: the marker lines are no part of the token and every field is read whole.
            assertThat(token).isEqualTo(AbmTestData.serverToken());
        }

        @Test
        @DisplayName("A bare envelope, as DER or base64, and a part without MIME headers are decrypted")
        void bareEnvelope_isDecrypted() {
            // Arrange: the envelope without S/MIME headers, holding the JSON without part headers.
            byte[] envelope = AbmTestData.envelope(AbmTestData.TOKEN_JSON.getBytes(StandardCharsets.UTF_8),
                    ABM.certificate());
            byte[] base64 = Base64.getMimeEncoder().encode(envelope);

            // Act: decrypt both forms.
            AbmServerToken fromDer = decryptor.decrypt(envelope, abmCertificate, abmKey);
            AbmServerToken fromBase64 = decryptor.decrypt(base64, abmCertificate, abmKey);

            // Assert: both answer the token.
            assertThat(fromDer).isEqualTo(AbmTestData.serverToken());
            assertThat(fromBase64).isEqualTo(AbmTestData.serverToken());
        }

        @Test
        @DisplayName("A token encrypted to another MDM server's certificate is refused with 400")
        void otherCertificate_isRefused() {
            // Arrange: a token Apple encrypted for another key.
            byte[] file = AbmTestData.p7mFile(AbmTestData.envelope(AbmTestData.tokenPart(AbmTestData.TOKEN_JSON),
                    OTHER_ABM.certificate()));

            // Act and Assert: refused as unreadable.
            assertThatThrownBy(() -> decryptor.decrypt(file, abmCertificate, abmKey))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", UNREADABLE);
        }

        @Test
        @DisplayName("A file that is no S/MIME message is refused with 400")
        void notAnEnvelope_isRefused() {
            // Arrange: a text file with MIME headers but no envelope, and one without a header end.
            byte[] noEnvelope = "Content-Type: text/plain\r\n\r\nnot an envelope".getBytes(StandardCharsets.UTF_8);
            byte[] noHeaderEnd = "Content-Type: text/plain".getBytes(StandardCharsets.UTF_8);

            // Act and Assert: both refused as unreadable.
            assertThatThrownBy(() -> decryptor.decrypt(noEnvelope, abmCertificate, abmKey))
                    .hasFieldOrPropertyWithValue("errorCode", UNREADABLE);
            assertThatThrownBy(() -> decryptor.decrypt(noHeaderEnd, abmCertificate, abmKey))
                    .hasFieldOrPropertyWithValue("errorCode", UNREADABLE);
        }

        @Test
        @DisplayName("A token without its access secret is refused with 400")
        void missingField_isRefused() {
            // Arrange: the JSON lacks access_secret.
            String json = AbmTestData.TOKEN_JSON.replace("\"access_secret\"", "\"other\"");
            byte[] file = AbmTestData.p7mFile(AbmTestData.envelope(AbmTestData.tokenPart(json), ABM.certificate()));

            // Act and Assert: refused as unreadable.
            assertThatThrownBy(() -> decryptor.decrypt(file, abmCertificate, abmKey))
                    .hasFieldOrPropertyWithValue("errorCode", UNREADABLE);
        }

        @Test
        @DisplayName("A token whose expiry is no date is refused without quoting the token")
        void malformedExpiry_isRefusedWithoutEchoingTheToken() {
            // Arrange: the expiry is not an ISO 8601 instant.
            String json = AbmTestData.TOKEN_JSON.replace("2027-12-20T10:15:30Z", "next year");
            byte[] file = AbmTestData.p7mFile(AbmTestData.envelope(AbmTestData.tokenPart(json), ABM.certificate()));

            // Act and Assert: refused, and neither the message nor any log line holds a value of the token.
            assertThatThrownBy(() -> decryptor.decrypt(file, abmCertificate, abmKey))
                    .hasFieldOrPropertyWithValue("errorCode", UNREADABLE)
                    .satisfies(exception -> assertThat(exception.getMessage())
                            .doesNotContain(AbmTestData.CONSUMER_SECRET, AbmTestData.ACCESS_SECRET));
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(AbmTestData.CONSUMER_SECRET,
                            AbmTestData.ACCESS_SECRET, AbmTestData.ACCESS_TOKEN);
                }
            }
        }

        @Test
        @DisplayName("The decrypted token prints only its expiry")
        void decryptedToken_printsNoSecret() {
            // Arrange: a decrypted token.
            byte[] file = AbmTestData.p7mFile(AbmTestData.envelope(AbmTestData.tokenPart(AbmTestData.TOKEN_JSON),
                    ABM.certificate()));
            AbmServerToken token = decryptor.decrypt(file, abmCertificate, abmKey);

            // Act: print it.
            String printed = token.toString();

            // Assert: no value but the expiry.
            assertThat(printed).contains("2027-12-20T10:15:30Z").doesNotContain(AbmTestData.CONSUMER_KEY,
                    AbmTestData.CONSUMER_SECRET, AbmTestData.ACCESS_TOKEN, AbmTestData.ACCESS_SECRET);
        }
    }
}
