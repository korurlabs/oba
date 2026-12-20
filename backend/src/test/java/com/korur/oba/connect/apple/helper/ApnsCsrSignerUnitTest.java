package com.korur.oba.connect.apple.helper;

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
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.bouncycastle.pkcs.jcajce.JcaPKCS10CertificationRequest;

// 3. Java SDK
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the push certificate request Ulak signs with the MDM vendor key: a new RSA 2048 key per request, a CSR
 * of that key, a vendor signature that verifies with the vendor certificate over the CSR bytes, and the
 * vendor chain up to an Apple root, all in the base64 plist Apple's portal reads.
 *
 * Bigger picture:
 * A throwaway root, intermediate and vendor certificate stand in for Apple's and Korur's, generated per run,
 * so no real credential is in the repository.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Signing an APNs request with the MDM vendor key")
class ApnsCsrSignerUnitTest {

    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();
    private static final String ORGANIZATION_NAME = "Korur B.V.";
    private static final Pattern PLIST_ENTRY = Pattern.compile("<key>([^<]+)</key>\\s*<string>([^<]*)</string>");

    @Mock
    private LoggingService loggingService;

    private Credential root;
    private Credential intermediate;
    private Credential vendor;
    private AppleCredentialHelper appleCredentialHelper;

    @BeforeEach
    void setUp() {
        Instant inAYear = Instant.now().plus(365, ChronoUnit.DAYS);
        root = AppleCredentialTestData.rsa("Throwaway Root CA", inAYear);
        intermediate = AppleCredentialTestData.issuedRsa("Throwaway Developer Relations CA", root, true);
        vendor = AppleCredentialTestData.issuedRsa("Throwaway MDM Vendor", intermediate, false);
        appleCredentialHelper = new AppleCredentialHelper(new AppleCredentialValidator(loggingService),
                loggingService);
    }

    private ApnsCsrSigner aSigner(List<X509Certificate> appleCertificates) {
        ApplePlatformSettings settings = new ApplePlatformSettings(vendor.certificate(),
                vendor.keyPair().getPrivate(), null);
        return new ApnsCsrSigner(settings, appleCredentialHelper, loggingService, appleCertificates);
    }

    private static List<String> plistValues(String request, String key) {
        String plist = new String(Base64.getDecoder().decode(request), StandardCharsets.UTF_8);
        List<String> values = new ArrayList<>();
        Matcher matcher = PLIST_ENTRY.matcher(plist);
        while (matcher.find()) {
            if (matcher.group(1).equals(key)) {
                values.add(matcher.group(2));
            }
        }
        return values;
    }

    private static List<X509Certificate> readChain(String pem) throws Exception {
        List<X509Certificate> chain = new ArrayList<>();
        try (PEMParser parser = new PEMParser(new StringReader(pem))) {
            Object block = parser.readObject();
            while (block != null) {
                chain.add(new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE)
                        .getCertificate((X509CertificateHolder) block));
                block = parser.readObject();
            }
        }
        return chain;
    }

    @Nested
    @DisplayName("createSignedRequest")
    class CreateSignedRequest {

        @Test
        @DisplayName("The plist holds each of the three keys Apple reads exactly once")
        void request_isBase64PlistWithTheThreeKeys() {
            // Arrange
            ApnsCsrSigner signer = aSigner(List.of(root.certificate(), intermediate.certificate()));

            // Act: a request is made.
            ApnsCsrSigner.SignedApnsRequest signed = signer.createSignedRequest(ORGANIZATION_NAME);

            // Assert: the file is base64 of an XML plist with the CSR, the chain and the signature.
            String plist = new String(Base64.getDecoder().decode(signed.request()), StandardCharsets.UTF_8);
            assertThat(plist).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>").contains("<plist version=\"1.0\">");
            assertThat(plistValues(signed.request(), "PushCertRequestCSR")).hasSize(1);
            assertThat(plistValues(signed.request(), "PushCertCertificateChain")).hasSize(1);
            assertThat(plistValues(signed.request(), "PushCertSignature")).hasSize(1);
        }

        @Test
        @DisplayName("The CSR is of a new RSA 2048 key, the one returned, and self-signed by it")
        void csr_isOfTheReturnedRsa2048Key() throws Exception {
            // Arrange
            ApnsCsrSigner signer = aSigner(List.of(root.certificate(), intermediate.certificate()));

            // Act: a request is made.
            ApnsCsrSigner.SignedApnsRequest signed = signer.createSignedRequest(ORGANIZATION_NAME);

            // Assert: the CSR verifies with its own key, an RSA 2048 key naming the organization.
            byte[] csrDer = Base64.getDecoder().decode(plistValues(signed.request(), "PushCertRequestCSR").getFirst());
            JcaPKCS10CertificationRequest csr = new JcaPKCS10CertificationRequest(new PKCS10CertificationRequest(csrDer))
                    .setProvider(BOUNCY_CASTLE);
            assertThat(csr.isSignatureValid(new JcaContentVerifierProviderBuilder().setProvider(BOUNCY_CASTLE)
                    .build(csr.getPublicKey()))).isTrue();
            RSAPublicKey csrKey = (RSAPublicKey) csr.getPublicKey();
            assertThat(csrKey.getModulus().bitLength()).isEqualTo(2048);
            assertThat(csr.getSubject().toString()).contains("O=" + ORGANIZATION_NAME);
            // Assert: the returned key is the CSR's key.
            PrivateKey returnedKey = appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED, "key",
                    signed.privateKeyPem());
            assertThat(((RSAPrivateCrtKey) returnedKey).getModulus()).isEqualTo(csrKey.getModulus());
        }

        @Test
        @DisplayName("The signature is SHA-256 RSA over the CSR bytes and verifies with the vendor certificate")
        void signature_verifiesWithVendorCertificate() throws Exception {
            // Arrange
            ApnsCsrSigner signer = aSigner(List.of(root.certificate(), intermediate.certificate()));

            // Act: a request is made.
            ApnsCsrSigner.SignedApnsRequest signed = signer.createSignedRequest(ORGANIZATION_NAME);

            // Assert: the vendor certificate verifies the signature over the CSR DER.
            byte[] csrDer = Base64.getDecoder().decode(plistValues(signed.request(), "PushCertRequestCSR").getFirst());
            byte[] signature = Base64.getDecoder().decode(plistValues(signed.request(), "PushCertSignature").getFirst());
            Signature verifier = Signature.getInstance("SHA256withRSA", BOUNCY_CASTLE);
            verifier.initVerify(vendor.certificate().getPublicKey());
            verifier.update(csrDer);
            assertThat(verifier.verify(signature)).isTrue();
        }

        @Test
        @DisplayName("The chain is the vendor certificate, its issuer and the root, in that order")
        void chain_isVendorIntermediateRoot() throws Exception {
            // Arrange: an unrelated CA with the same name as the intermediate is bundled first.
            Credential impostor = AppleCredentialTestData.issuedRsa("Throwaway Developer Relations CA", root, true);
            ApnsCsrSigner signer = aSigner(List.of(impostor.certificate(), root.certificate(),
                    intermediate.certificate()));

            // Act: a request is made.
            ApnsCsrSigner.SignedApnsRequest signed = signer.createSignedRequest(ORGANIZATION_NAME);

            // Assert: three certificates, each the issuer of the one before, the impostor left out.
            List<X509Certificate> chain = readChain(plistValues(signed.request(), "PushCertCertificateChain")
                    .getFirst());
            assertThat(chain).containsExactly(vendor.certificate(), intermediate.certificate(), root.certificate());
        }

        @Test
        @DisplayName("A new key is generated for every request")
        void everyRequest_hasItsOwnKey() {
            // Arrange
            ApnsCsrSigner signer = aSigner(List.of(root.certificate(), intermediate.certificate()));

            // Act: two requests are made.
            ApnsCsrSigner.SignedApnsRequest first = signer.createSignedRequest(ORGANIZATION_NAME);
            ApnsCsrSigner.SignedApnsRequest second = signer.createSignedRequest(ORGANIZATION_NAME);

            // Assert: the keys differ.
            assertThat(first.privateKeyPem()).isNotEqualTo(second.privateKeyPem());
        }

        @Test
        @DisplayName("A vendor certificate no bundled Apple certificate issued answers APL_INT_004")
        void vendorNotIssuedByApple_isRefused() {
            // Arrange: only the root is bundled, not the intermediate that issued the vendor certificate.
            ApnsCsrSigner signer = aSigner(List.of(root.certificate()));

            // Act and Assert
            assertThatThrownBy(() -> signer.createSignedRequest(ORGANIZATION_NAME))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.INT_APPLE_APNS_REQUEST_FAILED.getCode());
        }

        @Test
        @DisplayName("The bundled Apple certificates load, and a vendor certificate Apple did not issue is refused")
        void bundledAppleCertificates_loadAndRefuseThrowawayVendor() {
            // Arrange: the signer as the application builds it, with Apple's bundled certificates.
            ApplePlatformSettings settings = new ApplePlatformSettings(vendor.certificate(),
                    vendor.keyPair().getPrivate(), null);
            ApnsCsrSigner signer = new ApnsCsrSigner(settings, appleCredentialHelper, loggingService);

            // Act and Assert: the throwaway vendor certificate does not chain to Apple.
            assertThatThrownBy(() -> signer.createSignedRequest(ORGANIZATION_NAME))
                    .isInstanceOf(InternalServerErrorException.class);
        }

        @Test
        @DisplayName("No log line and no text form of the result carries the key or the request")
        void keyAndRequest_areNeverLoggedOrPrinted() {
            // Arrange
            ApnsCsrSigner signer = aSigner(List.of(root.certificate(), intermediate.certificate()));

            // Act: a request is made.
            ApnsCsrSigner.SignedApnsRequest signed = signer.createSignedRequest(ORGANIZATION_NAME);

            // Assert: the text form names nothing.
            assertThat(signed.toString()).doesNotContain(AppleCredentialTestData.pemBody(signed.privateKeyPem()));
            assertThat(signed.toString()).doesNotContain(signed.request());
            // Assert: no log argument holds the key or the request.
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument))
                            .doesNotContain(AppleCredentialTestData.pemBody(signed.privateKeyPem()))
                            .doesNotContain(signed.request());
                }
            }
        }
    }
}
