package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleCredentialValidatorLogConstant;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class AppleCredentialHelperUnitTest {

    private static final Instant EXPIRY = Instant.now().plus(30, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
    private static final Credential EC = AppleCredentialTestData.ecP384("EC", EXPIRY);
    private static final Credential RSA = AppleCredentialTestData.rsa("RSA", EXPIRY);
    private static final Credential OTHER_RSA = AppleCredentialTestData.rsa("Other RSA", EXPIRY);
    // What openssl pkcs12 -nodes writes before each block of a converted .p12.
    private static final String BAG_ATTRIBUTES = "Bag Attributes\n    localKeyID: 01 02 03 04\n"
            + "subject=CN = APSP:0000\nissuer=CN = Apple Worldwide Developer Relations\n";
    private static final String CERTIFICATE_LABEL = "APNs certificate";
    private static final String KEY_LABEL = "APNs private key";

    @Mock
    private LoggingService loggingService;

    private AppleCredentialHelper helper;

    @BeforeEach
    void setUp() {
        helper = new AppleCredentialHelper(new AppleCredentialValidator(loggingService), loggingService);
    }

    @Nested
    @DisplayName("Reading a certificate")
    class ReadCertificate {

        @Test
        @DisplayName("A raw certificate PEM is read")
        void rawPem_isRead() {
            // Arrange
            String value = RSA.certificatePem();

            // Act
            X509Certificate certificate = helper.readCertificate(AppleCredentialSource.UPLOAD, CERTIFICATE_LABEL,
                    value);

            // Assert
            assertThat(certificate).isEqualTo(RSA.certificate());
        }

        @Test
        @DisplayName("The base64 of a certificate PEM, with line breaks, is read")
        void base64WithLineBreaks_isRead() {
            // Arrange
            String value = Base64.getMimeEncoder().encodeToString(
                    EC.certificatePem().getBytes(StandardCharsets.UTF_8));

            // Act
            X509Certificate certificate = helper.readCertificate(AppleCredentialSource.STORED, CERTIFICATE_LABEL,
                    value);

            // Assert
            assertThat(certificate).isEqualTo(EC.certificate());
        }

        @Test
        @DisplayName("A PEM with the Bag Attributes openssl pkcs12 writes before it is read")
        void bagAttributesPreamble_isRead() {
            // Arrange
            String value = BAG_ATTRIBUTES + RSA.certificatePem();

            // Act
            X509Certificate certificate = helper.readCertificate(AppleCredentialSource.UPLOAD, CERTIFICATE_LABEL,
                    value);

            // Assert
            assertThat(certificate).isEqualTo(RSA.certificate());
        }

        @Test
        @DisplayName("Of a chain, the first certificate is read")
        void chain_isReadAsFirstCertificate() {
            // Arrange
            String value = EC.certificatePem() + RSA.certificatePem();

            // Act
            X509Certificate certificate = helper.readCertificate(AppleCredentialSource.UPLOAD, CERTIFICATE_LABEL,
                    value);

            // Assert
            assertThat(certificate).isEqualTo(EC.certificate());
        }

        @Test
        @DisplayName("An uploaded key in place of a certificate is refused with 400, naming the label but not the value")
        void uploadedKey_isRefusedAsBadRequest() {
            // Arrange
            String value = RSA.pkcs8KeyPem();

            // Act
            BadRequestException exception = catchThrowableOfType(BadRequestException.class,
                    () -> helper.readCertificate(AppleCredentialSource.UPLOAD, CERTIFICATE_LABEL, value));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.API_APPLE_CERTIFICATE_UNREADABLE.getCode());
            assertThat(exception.getMessage()).doesNotContain(AppleCredentialTestData.pemBody(value));
            assertThat(exception.getErrorValues()).isNull();
            assertThat(exception).hasNoCause();
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(AppleCredentialValidatorLogConstant.UPLOADED_CREDENTIAL_REFUSED), eq(CERTIFICATE_LABEL),
                    eq(ExceptionDomainAppleError.API_APPLE_CERTIFICATE_UNREADABLE.getCode()));
        }

        @Test
        @DisplayName("Base64 with characters outside the alphabet is refused, not skipped")
        void base64WithForeignCharacters_isRefused() {
            // Arrange
            String base64 = RSA.certificateBase64();
            String value = base64.substring(0, 40) + "%*" + base64.substring(40);

            // Act
            BadRequestException exception = catchThrowableOfType(BadRequestException.class,
                    () -> helper.readCertificate(AppleCredentialSource.UPLOAD, CERTIFICATE_LABEL, value));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.API_APPLE_CERTIFICATE_UNREADABLE.getCode());
            assertThat(exception.getMessage()).doesNotContain(value);
        }

        @Test
        @DisplayName("A stored value that no longer reads is a server fault")
        void storedGarbage_isServerFault() {
            // Arrange
            String value = "not a certificate";

            // Act
            InternalServerErrorException exception = catchThrowableOfType(InternalServerErrorException.class,
                    () -> helper.readCertificate(AppleCredentialSource.STORED, CERTIFICATE_LABEL, value));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode());
            assertThat(exception.getMessage()).doesNotContain(value);
        }
    }

    @Nested
    @DisplayName("Reading a private key")
    class ReadPrivateKey {

        @Test
        @DisplayName("A raw PKCS#8 RSA key is read")
        void pkcs8Pem_isRead() {
            // Arrange
            String value = RSA.pkcs8KeyPem();

            // Act
            PrivateKey key = helper.readPrivateKey(AppleCredentialSource.STORED, KEY_LABEL, value);

            // Assert
            assertThat(key.getEncoded()).isEqualTo(RSA.keyPair().getPrivate().getEncoded());
        }

        @Test
        @DisplayName("A PKCS#8 EC key given as base64 is read")
        void pkcs8Base64_isRead() {
            // Arrange
            String value = EC.pkcs8KeyBase64();

            // Act
            PrivateKey key = helper.readPrivateKey(AppleCredentialSource.STORED, KEY_LABEL, value);

            // Assert
            assertThat(key.getEncoded()).isEqualTo(EC.keyPair().getPrivate().getEncoded());
        }

        @Test
        @DisplayName("A PKCS#1 RSA key given as base64 is read")
        void pkcs1Base64_isRead() {
            // Arrange
            String value = AppleCredentialTestData.base64(RSA.traditionalKeyPem());

            // Act
            PrivateKey key = helper.readPrivateKey(AppleCredentialSource.UPLOAD, KEY_LABEL, value);

            // Assert
            assertThat(key.getEncoded()).isEqualTo(RSA.keyPair().getPrivate().getEncoded());
        }

        @Test
        @DisplayName("A SEC1 EC key with its EC PARAMETERS block, as openssl ecparam writes it, is read")
        void sec1WithParameters_isRead() {
            // Arrange
            String parameters = "-----BEGIN EC PARAMETERS-----\nBgUrgQQAIg==\n-----END EC PARAMETERS-----\n";
            String value = parameters + EC.traditionalKeyPem();

            // Act
            PrivateKey key = helper.readPrivateKey(AppleCredentialSource.UPLOAD, KEY_LABEL, value);

            // Assert
            assertThat(key.getEncoded()).isEqualTo(EC.keyPair().getPrivate().getEncoded());
        }

        @Test
        @DisplayName("A key with the Bag Attributes openssl pkcs12 writes before it is read")
        void bagAttributesPreamble_isRead() {
            // Arrange
            String value = BAG_ATTRIBUTES + RSA.pkcs8KeyPem();

            // Act
            PrivateKey key = helper.readPrivateKey(AppleCredentialSource.UPLOAD, KEY_LABEL, value);

            // Assert
            assertThat(key.getEncoded()).isEqualTo(RSA.keyPair().getPrivate().getEncoded());
        }

        @Test
        @DisplayName("An encrypted key is refused with 400, because Ulak holds no password for it")
        void encryptedKey_isRefusedAsBadRequest() {
            // Arrange
            String value = EC.encryptedPkcs8KeyPem();

            // Act
            BadRequestException exception = catchThrowableOfType(BadRequestException.class,
                    () -> helper.readPrivateKey(AppleCredentialSource.UPLOAD, KEY_LABEL, value));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.API_APPLE_PRIVATE_KEY_UNREADABLE.getCode());
            assertThat(exception.getMessage()).doesNotContain(AppleCredentialTestData.pemBody(value));
            assertThat(exception).hasNoCause();
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(AppleCredentialValidatorLogConstant.UPLOADED_CREDENTIAL_REFUSED), eq(KEY_LABEL),
                    eq(ExceptionDomainAppleError.API_APPLE_PRIVATE_KEY_UNREADABLE.getCode()));
        }

        @Test
        @DisplayName("A stored certificate in place of a key is a server fault, without the value in the message")
        void storedCertificate_isServerFault() {
            // Arrange
            String value = RSA.certificateBase64();

            // Act
            InternalServerErrorException exception = catchThrowableOfType(InternalServerErrorException.class,
                    () -> helper.readPrivateKey(AppleCredentialSource.STORED, KEY_LABEL, value));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode());
            assertThat(exception.getMessage()).doesNotContain(value);
        }
    }

    @Nested
    @DisplayName("Proving a key belongs to its certificate")
    class EnsureKeyMatchesCertificate {

        @Test
        @DisplayName("An RSA certificate's own key passes")
        void rsaOwnKey_passes() {
            // Arrange
            PrivateKey key = RSA.keyPair().getPrivate();

            // Act and Assert
            assertThatCode(() -> helper.ensureKeyMatchesCertificate(AppleCredentialSource.UPLOAD, KEY_LABEL, key,
                    CERTIFICATE_LABEL, RSA.certificate())).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An EC certificate's own key passes")
        void ecOwnKey_passes() {
            // Arrange
            PrivateKey key = EC.keyPair().getPrivate();

            // Act and Assert
            assertThatCode(() -> helper.ensureKeyMatchesCertificate(AppleCredentialSource.STORED, KEY_LABEL, key,
                    CERTIFICATE_LABEL, EC.certificate())).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An uploaded RSA key of another certificate is refused with 400")
        void otherRsaKey_isRefusedAsBadRequest() {
            // Arrange
            PrivateKey key = OTHER_RSA.keyPair().getPrivate();

            // Act
            BadRequestException exception = catchThrowableOfType(BadRequestException.class,
                    () -> helper.ensureKeyMatchesCertificate(AppleCredentialSource.UPLOAD, KEY_LABEL, key,
                            CERTIFICATE_LABEL, RSA.certificate()));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.API_APPLE_KEY_CERTIFICATE_MISMATCH.getCode());
        }

        @Test
        @DisplayName("An uploaded EC key against an RSA certificate is refused with 400")
        void ecKeyForRsaCertificate_isRefusedAsBadRequest() {
            // Arrange
            PrivateKey key = EC.keyPair().getPrivate();

            // Act
            BadRequestException exception = catchThrowableOfType(BadRequestException.class,
                    () -> helper.ensureKeyMatchesCertificate(AppleCredentialSource.UPLOAD, KEY_LABEL, key,
                            CERTIFICATE_LABEL, RSA.certificate()));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.API_APPLE_KEY_CERTIFICATE_MISMATCH.getCode());
        }

        @Test
        @DisplayName("A stored EC key of another certificate is a server fault")
        void storedMismatch_isServerFault() {
            // Arrange
            PrivateKey key = AppleCredentialTestData.ecP384("Other EC", EXPIRY).keyPair().getPrivate();

            // Act
            InternalServerErrorException exception = catchThrowableOfType(InternalServerErrorException.class,
                    () -> helper.ensureKeyMatchesCertificate(AppleCredentialSource.STORED, KEY_LABEL, key,
                            CERTIFICATE_LABEL, EC.certificate()));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.INT_APPLE_STORED_KEY_CERTIFICATE_MISMATCH.getCode());
        }

        @Test
        @DisplayName("An uploaded key that is neither RSA nor EC is refused with 400")
        void edwardsKey_isRefusedAsUnsupported() throws Exception {
            // Arrange
            PrivateKey key = KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPrivate();

            // Act
            BadRequestException exception = catchThrowableOfType(BadRequestException.class,
                    () -> helper.ensureKeyMatchesCertificate(AppleCredentialSource.UPLOAD, KEY_LABEL, key,
                            CERTIFICATE_LABEL, RSA.certificate()));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.API_APPLE_KEY_ALGORITHM_UNSUPPORTED.getCode());
        }
    }

    @Nested
    @DisplayName("Reading the subject UID")
    class FindSubjectUid {

        @Test
        @DisplayName("The push topic in the subject UID is read as written")
        void subjectUid_isRead() {
            // Arrange: a push certificate naming its topic.
            Credential push = AppleCredentialTestData.pushCertificate(AppleCredentialTestData.rsaKeyPair(),
                    "com.apple.mgmt.External.0f3c-11aa", Instant.now().plus(30, ChronoUnit.DAYS));

            // Act and Assert
            assertThat(helper.findSubjectUid(push.certificate())).isEqualTo("com.apple.mgmt.External.0f3c-11aa");
        }

        @Test
        @DisplayName("A subject without a UID reads as none")
        void noSubjectUid_isNull() {
            // Arrange
            Credential plain = AppleCredentialTestData.rsa("No UID", Instant.now().plus(30, ChronoUnit.DAYS));

            // Act and Assert
            assertThat(helper.findSubjectUid(plain.certificate())).isNull();
        }
    }

    @Nested
    @DisplayName("Writing a certificate as PEM")
    class WriteCertificatePem {

        @Test
        @DisplayName("The PEM holds the certificate alone and reads back to it")
        void certificate_isWrittenAlone() {
            // Arrange
            Credential credential = AppleCredentialTestData.rsa("Written", Instant.now().plus(30, ChronoUnit.DAYS));

            // Act
            String pem = helper.writeCertificatePem(AppleCredentialSource.UPLOAD, "certificate",
                    credential.certificate());

            // Assert
            assertThat(pem).startsWith("-----BEGIN CERTIFICATE-----").doesNotContain("PRIVATE KEY");
            assertThat(helper.readCertificate(AppleCredentialSource.STORED, "certificate", pem))
                    .isEqualTo(credential.certificate());
        }
    }

    @Nested
    @DisplayName("Writing a certificate as DER")
    class WriteCertificateDer {

        @Test
        @DisplayName("The DER is the certificate's own encoding")
        void certificate_isWrittenAsItsEncoding() throws Exception {
            // Arrange: a certificate as Ulak stores it.
            Credential credential = AppleCredentialTestData.rsa("Escrow", Instant.now().plus(30, ChronoUnit.DAYS));

            // Act: write it as DER.
            byte[] der = helper.writeCertificateDer(AppleCredentialSource.STORED, "escrow certificate",
                    credential.certificate());

            // Assert: the bytes are the certificate's DER.
            assertThat(der).isEqualTo(credential.certificate().getEncoded());
        }

        @Test
        @DisplayName("A stored certificate that cannot be encoded answers 500 APL_INT_001")
        void unencodableStoredCertificate_answersInternalError() throws Exception {
            // Arrange: a certificate whose encoding fails.
            X509Certificate certificate = mock(X509Certificate.class);
            when(certificate.getEncoded()).thenThrow(new CertificateEncodingException("unencodable"));

            // Act: try to write it.
            InternalServerErrorException refusal = catchThrowableOfType(InternalServerErrorException.class,
                    () -> helper.writeCertificateDer(AppleCredentialSource.STORED, "escrow certificate", certificate));

            // Assert: refused as a stored credential that cannot be read.
            assertThat(refusal.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode());
        }
    }
}
