package com.korur.oba.connect.apple.helper;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.ASN1Sequence;
import org.bouncycastle.asn1.ASN1TaggedObject;
import org.bouncycastle.asn1.ASN1UTF8String;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x500.style.IETFUtils;
import org.bouncycastle.asn1.x509.AuthorityKeyIdentifier;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.SubjectKeyIdentifier;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.bouncycastle.pkcs.jcajce.JcaPKCS10CertificationRequestBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Provider;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeIssuedCertificate;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository;
import com.korur.oba.connect.apple.validator.AppleAcmeOrderValidator;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Reading certificate requests and issuing Mac identities")
class AppleAcmeCertificateHelperUnitTest {

    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();
    private static final String PERMANENT_IDENTIFIER = "1.3.6.1.5.5.7.8.3";

    @Mock
    private AESEncryptionService aesEncryptionService;

    @Mock
    private AppleAcmeOrderRepository appleAcmeOrderRepository;

    private AppleAcmeCertificateHelper helper;
    private KeyPair deviceKey;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        helper = new AppleAcmeCertificateHelper(
                new AppleCredentialHelper(new AppleCredentialValidator(loggingService), loggingService),
                aesEncryptionService, new AppleAcmeOrderValidator(appleAcmeOrderRepository, loggingService),
                loggingService);
        deviceKey = aDeviceKey();
    }

    @Nested
    @DisplayName("readCertificateRequest")
    class ReadCertificateRequest {

        @Test
        @DisplayName("A request signed by the attested key is accepted")
        void attestedKey_isAccepted() throws Exception {
            // Arrange
            AppleAcmeOrder order = anOrder(deviceKey);
            String csr = aCsr(deviceKey, deviceKey);

            // Act
            PKCS10CertificationRequest request = helper.readCertificateRequest(order, csr);

            // Assert
            assertThat(request.getSubjectPublicKeyInfo().getEncoded()).isEqualTo(deviceKey.getPublic().getEncoded());
        }

        @Test
        @DisplayName("A request for another key than the attested one is refused as badCSR")
        void otherKey_isRefused() {
            // Arrange: the order attested one key, the request carries another.
            AppleAcmeOrder order = anOrder(deviceKey);
            KeyPair otherKey = aDeviceKey();
            String csr = aCsr(otherKey, otherKey);

            // Act & Assert
            assertRefused(order, csr);
        }

        @Test
        @DisplayName("A request whose signature does not verify is refused as badCSR")
        void badSignature_isRefused() {
            // Arrange: the attested key in the request, signed by another key.
            AppleAcmeOrder order = anOrder(deviceKey);
            String csr = aCsr(deviceKey, aDeviceKey());

            // Act & Assert
            assertRefused(order, csr);
        }

        @Test
        @DisplayName("A missing, non-base64url or non-PKCS#10 request is refused as badCSR")
        void unreadable_isRefused() {
            // Arrange
            AppleAcmeOrder order = anOrder(deviceKey);
            String notDer = Base64.getUrlEncoder().withoutPadding().encodeToString("not a request".getBytes());

            // Act & Assert
            assertRefused(order, null);
            assertRefused(order, " ");
            assertRefused(order, "not+base64url/");
            assertRefused(order, notDer);
        }

        private void assertRefused(AppleAcmeOrder order, String csr) {
            assertThatThrownBy(() -> helper.readCertificateRequest(order, csr))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionDomainAppleError.API_APPLE_ACME_CSR_REFUSED.getCode());
        }
    }

    @Nested
    @DisplayName("issueCertificate")
    class IssueCertificate {

        @Test
        @DisplayName("The identity names the attested serial and UDID, may only sign, and chains to the device CA")
        void attestedOrder_issuesBoundIdentity() throws Exception {
            // Arrange
            Credential deviceCa = AppleCredentialTestData.ecP384("Ulak Device CA", Instant.now().plus(Duration.ofDays(3650)));
            AppleConnection connection = aConnection(deviceCa);
            AppleAcmeOrder order = anOrder(deviceKey);
            PKCS10CertificationRequest request = helper.readCertificateRequest(order, aCsr(deviceKey, deviceKey));
            Instant now = Instant.parse("2026-12-20T10:15:30.456Z");

            // Act
            AppleAcmeIssuedCertificate issued = helper.issueCertificate(connection, order, request, now);

            // Assert: the chain is the leaf, then the device CA.
            List<X509Certificate> chain = readChain(issued.chainPem());
            assertThat(chain).hasSize(2);
            X509Certificate leaf = chain.get(0);
            assertThat(chain.get(1)).isEqualTo(deviceCa.certificate());
            leaf.verify(deviceCa.certificate().getPublicKey());
            assertThat(leaf.getPublicKey().getEncoded()).isEqualTo(deviceKey.getPublic().getEncoded());
            // Assert: fingerprint and a year of validity in whole seconds.
            assertThat(issued.certificateSha256()).isEqualTo(DigestUtils.sha256Hex(leaf.getEncoded()));
            assertThat(leaf.getNotBefore().toInstant()).isEqualTo(Instant.parse("2026-12-20T10:15:30Z"));
            assertThat(issued.notAfter()).isEqualTo(Instant.parse("2027-12-20T10:15:30Z"));
            assertThat(leaf.getNotAfter().toInstant()).isEqualTo(issued.notAfter());
            // Assert: subject serialNumber, no CA, digitalSignature only, no extended key usage.
            X509CertificateHolder holder = new X509CertificateHolder(leaf.getEncoded());
            X500Name subject = holder.getSubject();
            assertThat(IETFUtils.valueToString(subject.getRDNs(BCStyle.SERIALNUMBER)[0].getFirst().getValue()))
                    .isEqualTo("C02TESTSERIAL");
            assertThat(leaf.getBasicConstraints()).isEqualTo(-1);
            assertThat(leaf.getKeyUsage()).containsExactly(true, false, false, false, false, false, false, false,
                    false);
            assertThat(leaf.getExtendedKeyUsage()).isNull();
            assertThat(leaf.getCriticalExtensionOIDs()).contains(Extension.keyUsage.getId(),
                    Extension.basicConstraints.getId());
            // Assert: the SAN holds the serial and the UDID as permanent-identifier names.
            assertThat(readPermanentIdentifiers(holder)).containsExactly("C02TESTSERIAL", "00008103-TESTUDID");
            // Assert: AKI is the CA's key id, SKI the device key's, both the SHA-1 key ids the device CA uses.
            JcaX509ExtensionUtils keyIds = new JcaX509ExtensionUtils();
            assertThat(AuthorityKeyIdentifier.fromExtensions(holder.getExtensions()).getKeyIdentifierOctets())
                    .isEqualTo(keyIds.createSubjectKeyIdentifier(deviceCa.certificate().getPublicKey())
                            .getKeyIdentifier());
            assertThat(SubjectKeyIdentifier.fromExtensions(holder.getExtensions()).getKeyIdentifier())
                    .isEqualTo(keyIds.createSubjectKeyIdentifier(deviceKey.getPublic()).getKeyIdentifier());
        }

        @Test
        @DisplayName("Two identities get different random serial numbers")
        void twoIssuances_differInSerial() {
            // Arrange
            Credential deviceCa = AppleCredentialTestData.ecP384("Ulak Device CA", Instant.now().plus(Duration.ofDays(3650)));
            AppleConnection connection = aConnection(deviceCa);
            AppleAcmeOrder order = anOrder(deviceKey);
            PKCS10CertificationRequest request = helper.readCertificateRequest(order, aCsr(deviceKey, deviceKey));

            // Act
            X509Certificate first = readChain(helper.issueCertificate(connection, order, request, Instant.now()).chainPem()).get(0);
            X509Certificate second = readChain(helper.issueCertificate(connection, order, request, Instant.now()).chainPem()).get(0);

            // Assert
            assertThat(first.getSerialNumber()).isPositive().isNotEqualTo(second.getSerialNumber());
        }

        @Test
        @DisplayName("An identity never outlives the device CA")
        void caExpiringSoon_capsNotAfter() {
            // Arrange: the device CA expires in 30 days.
            Instant now = Instant.parse("2026-12-20T10:00:00Z");
            Credential deviceCa = AppleCredentialTestData.ecP384("Ulak Device CA", now.plus(Duration.ofDays(30)));
            AppleConnection connection = aConnection(deviceCa);
            AppleAcmeOrder order = anOrder(deviceKey);
            PKCS10CertificationRequest request = helper.readCertificateRequest(order, aCsr(deviceKey, deviceKey));

            // Act
            AppleAcmeIssuedCertificate issued = helper.issueCertificate(connection, order, request, now);

            // Assert
            assertThat(issued.notAfter()).isEqualTo(deviceCa.certificate().getNotAfter().toInstant());
        }

        private AppleConnection aConnection(Credential deviceCa) {
            AppleConnection connection = AppleConnection.builder()
                    .deviceCaCertificate(deviceCa.certificatePem())
                    .deviceCaKeyEncrypted("sealed-device-ca-key")
                    .build();
            when(aesEncryptionService.decrypt("sealed-device-ca-key")).thenReturn(deviceCa.pkcs8KeyPem());
            return connection;
        }
    }

    private static AppleAcmeOrder anOrder(KeyPair attestedKey) {
        AppleAcmeOrder order = AppleAcmeOrder.builder()
                .serialNumber("C02TESTSERIAL")
                .attestedUdid("00008103-TESTUDID")
                .attestedKeySha256(DigestUtils.sha256Hex(attestedKey.getPublic().getEncoded()))
                .status(AppleAcmeOrderStatus.READY)
                .build();
        order.setId(UUID.randomUUID());
        return order;
    }

    private static KeyPair aDeviceKey() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC", BOUNCY_CASTLE);
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    // A PKCS#10 request carrying one key and signed by another (the same for a valid request), base64url.
    private static String aCsr(KeyPair subjectKey, KeyPair signingKey) {
        try {
            PKCS10CertificationRequest request = new JcaPKCS10CertificationRequestBuilder(
                    new X500Name("CN=Test Mac"), subjectKey.getPublic())
                    .build(new JcaContentSignerBuilder("SHA256withECDSA").setProvider(BOUNCY_CASTLE)
                            .build(signingKey.getPrivate()));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(request.getEncoded());
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static List<X509Certificate> readChain(String pem) {
        try {
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            Collection<? extends java.security.cert.Certificate> read =
                    factory.generateCertificates(new ByteArrayInputStream(pem.getBytes()));
            List<X509Certificate> chain = new ArrayList<>();
            for (java.security.cert.Certificate certificate : read) {
                chain.add((X509Certificate) certificate);
            }
            return chain;
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static List<String> readPermanentIdentifiers(X509CertificateHolder holder) {
        GeneralNames names = GeneralNames.fromExtensions(holder.getExtensions(), Extension.subjectAlternativeName);
        List<String> values = new ArrayList<>();
        for (GeneralName name : names.getNames()) {
            ASN1Sequence otherName = ASN1Sequence.getInstance(name.getName());
            assertThat(ASN1ObjectIdentifier.getInstance(otherName.getObjectAt(0)).getId())
                    .isEqualTo(PERMANENT_IDENTIFIER);
            ASN1Sequence permanentIdentifier = ASN1Sequence.getInstance(
                    ASN1TaggedObject.getInstance(otherName.getObjectAt(1)).getExplicitBaseObject());
            values.add(ASN1UTF8String.getInstance(permanentIdentifier.getObjectAt(0)).getString());
        }
        return values;
    }
}
