package com.korur.oba.connect.apple.mdm.helper;

// 2. Third-party
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.Provider;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfigurationProfileSignerUnitTest {

    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();
    private static final Instant EXPIRY = Instant.now().plus(365, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
    private static final Credential PROFILE_SIGNER = AppleCredentialTestData.rsa("Ulak Profile Signing", EXPIRY);
    private static final String ENCRYPTED_SIGNER_KEY = "encrypted-profile-signer-key";
    private static final byte[] PROFILE = "<plist><dict/></plist>".getBytes(StandardCharsets.UTF_8);

    @Mock
    private AESEncryptionService aesEncryptionService;

    @Mock
    private LoggingService loggingService;

    private ConfigurationProfileSigner aSigner() {
        AppleCredentialHelper credentialHelper =
                new AppleCredentialHelper(new AppleCredentialValidator(loggingService), loggingService);
        return new ConfigurationProfileSigner(credentialHelper, aesEncryptionService, loggingService);
    }

    private static AppleConnection aConnectionSignedBy(Credential signer) {
        AppleConnection connection = AppleConnection.builder()
                .profileSigningCertificate(signer.certificatePem())
                .profileSigningKeyEncrypted(ENCRYPTED_SIGNER_KEY)
                .organizationId(UUID.randomUUID())
                .build();
        connection.setId(UUID.randomUUID());
        return connection;
    }

    @Nested
    @DisplayName("sign")
    class Sign {

        @Test
        @DisplayName("The signature encapsulates the profile, includes the signer certificate and verifies")
        void storedSigner_encapsulatesTheProfileAndVerifies() throws Exception {
            // Arrange: the stored signer key decrypts to the signer's PEM.
            when(aesEncryptionService.decrypt(ENCRYPTED_SIGNER_KEY)).thenReturn(PROFILE_SIGNER.pkcs8KeyPem());

            // Act
            byte[] signedProfile = aSigner().sign(aConnectionSignedBy(PROFILE_SIGNER), PROFILE);

            // Assert: the content is the profile and the one signer verifies against the included certificate.
            CMSSignedData signedData = new CMSSignedData(signedProfile);
            assertThat((byte[]) signedData.getSignedContent().getContent()).isEqualTo(PROFILE);
            SignerInformation signer = signedData.getSignerInfos().getSigners().iterator().next();
            Collection<X509CertificateHolder> certificates = signedData.getCertificates().getMatches(signer.getSID());
            X509CertificateHolder certificate = certificates.iterator().next();
            assertThat(certificate.getSerialNumber()).isEqualTo(PROFILE_SIGNER.certificate().getSerialNumber());
            assertThat(signer.verify(new JcaSimpleSignerInfoVerifierBuilder().setProvider(BOUNCY_CASTLE)
                    .build(certificate))).isTrue();
        }

        @Test
        @DisplayName("A signer key the RSA algorithm cannot use ends with the signing error code")
        void signerKeyOfAnotherAlgorithm_endsWithTheSigningCode() {
            // Arrange: certificate and key are an EC pair, which SHA256withRSA cannot sign with.
            Credential ecSigner = AppleCredentialTestData.ecP384("EC Signing", EXPIRY);
            when(aesEncryptionService.decrypt(ENCRYPTED_SIGNER_KEY)).thenReturn(ecSigner.pkcs8KeyPem());

            // Act and Assert
            assertThatThrownBy(() -> aSigner().sign(aConnectionSignedBy(ecSigner), PROFILE))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_INT_005");
        }
    }
}
