package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

// 2. Third-party
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.ASN1String;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;

// 3. Java SDK
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionKeyRole;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

/**
 * Purpose:
 * Generates the key pairs of a connection once and checks each pair against its role: algorithm, size,
 * validity, constraints, key usage, subject, encryption and read-back.
 *
 * Bigger picture:
 * The generator runs with the real credential helper and encryption service, so the stored values are
 * proven to read back as they are read when used. RSA generation takes seconds, so one connection is
 * generated for the class and a second only where two connections are compared.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class AppleConnectionKeyGeneratorUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T10:15:30Z");
    // A comma and a plus sign, which the subject must escape rather than read as separate names.
    private static final String ORGANIZATION_NAME = "Korur, Labs + Partners";
    private static final String KEY_USAGE_DIGITAL_SIGNATURE = "digitalSignature";
    private static final String KEY_USAGE_KEY_ENCIPHERMENT = "keyEncipherment";
    private static final String KEY_USAGE_KEY_CERT_SIGN = "keyCertSign";
    private static final String KEY_USAGE_CRL_SIGN = "cRLSign";
    // Bit names of the X.509 key usage extension, in bit order.
    private static final List<String> KEY_USAGE_NAMES = List.of(KEY_USAGE_DIGITAL_SIGNATURE, "nonRepudiation",
            KEY_USAGE_KEY_ENCIPHERMENT, "dataEncipherment", "keyAgreement", KEY_USAGE_KEY_CERT_SIGN,
            KEY_USAGE_CRL_SIGN, "encipherOnly", "decipherOnly");
    private static final String BASIC_CONSTRAINTS_OID = "2.5.29.19";
    private static final String KEY_USAGE_OID = "2.5.29.15";

    private static AESEncryptionService aesEncryptionService;
    private static AppleCredentialHelper appleCredentialHelper;
    private static AppleConnectionKeyGenerator generator;
    private static AppleConnection connection;

    /**
     * Purpose:
     * Builds the generator on a fixed clock and generates one connection's pairs for the class.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeAll
    static void generateOneConnection() {
        LoggingService loggingService = mock(LoggingService.class);
        aesEncryptionService = new AESEncryptionService("apple-connection-key-generator-test-secret");
        appleCredentialHelper = new AppleCredentialHelper(new AppleCredentialValidator(loggingService),
                loggingService);
        generator = new AppleConnectionKeyGenerator(appleCredentialHelper, aesEncryptionService, loggingService,
                Clock.fixed(NOW, ZoneOffset.UTC));
        connection = aConnection();
        generator.generateKeys(connection, ORGANIZATION_NAME);
    }

    /**
     * Purpose:
     * A new connection of an organization, before its keys exist.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the unsaved connection
     */
    private static AppleConnection aConnection() {
        return AppleConnection.builder()
                .organizationId(UUID.randomUUID())
                .build();
    }

    /**
     * Purpose:
     * The stored certificate PEM of a role.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param generated the connection the keys were generated on
     * @param role      the role of the pair
     * @return the certificate PEM
     */
    private static String certificatePemOf(AppleConnection generated, AppleConnectionKeyRole role) {
        switch (role) {
            case DEVICE_CA:
                return generated.getDeviceCaCertificate();
            case PROFILE_SIGNER:
                return generated.getProfileSigningCertificate();
            case FILEVAULT_ESCROW:
                return generated.getFilevaultEscrowCertificate();
            default:
                return generated.getAbmCertificate();
        }
    }

    /**
     * Purpose:
     * The stored encrypted private key of a role.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param generated the connection the keys were generated on
     * @param role      the role of the pair
     * @return the encrypted private key
     */
    private static String encryptedKeyOf(AppleConnection generated, AppleConnectionKeyRole role) {
        switch (role) {
            case DEVICE_CA:
                return generated.getDeviceCaKeyEncrypted();
            case PROFILE_SIGNER:
                return generated.getProfileSigningKeyEncrypted();
            case FILEVAULT_ESCROW:
                return generated.getFilevaultEscrowKeyEncrypted();
            default:
                return generated.getAbmKeyEncrypted();
        }
    }

    /**
     * Purpose:
     * The stored expiry of a role.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param role the role of the pair
     * @return the stored not-after date
     */
    private static Instant notAfterOf(AppleConnectionKeyRole role) {
        switch (role) {
            case DEVICE_CA:
                return connection.getDeviceCaNotAfter();
            case PROFILE_SIGNER:
                return connection.getProfileSigningNotAfter();
            case FILEVAULT_ESCROW:
                return connection.getFilevaultEscrowNotAfter();
            default:
                return connection.getAbmNotAfter();
        }
    }

    /**
     * Purpose:
     * Reads a role's stored certificate as Ulak reads it when it uses it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param role the role of the pair
     * @return the certificate
     */
    private static X509Certificate certificateOf(AppleConnectionKeyRole role) {
        return appleCredentialHelper.readCertificate(AppleCredentialSource.STORED, role.getLabel(),
                certificatePemOf(connection, role));
    }

    /**
     * Purpose:
     * The names of the key usage bits a certificate sets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param certificate the certificate
     * @return the names of the set bits, in bit order
     */
    private static List<String> keyUsagesOf(X509Certificate certificate) {
        boolean[] bits = certificate.getKeyUsage();
        List<String> usages = new ArrayList<>();
        for (int bit = 0; bit < bits.length; bit++) {
            if (bits[bit]) {
                usages.add(KEY_USAGE_NAMES.get(bit));
            }
        }
        return usages;
    }

    /**
     * Purpose:
     * The value of one attribute of a certificate's subject.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param certificate the certificate
     * @param attribute   the attribute, such as the organization (O) or the common name (CN)
     * @return the attribute's value as text
     */
    private static String subjectValueOf(X509Certificate certificate, ASN1ObjectIdentifier attribute) {
        X500Name subject = X500Name.getInstance(certificate.getSubjectX500Principal().getEncoded());
        // The decoded value, without the escaping a distinguished name string would add.
        return ((ASN1String) subject.getRDNs(attribute)[0].getFirst().getValue()).getString();
    }

    /**
     * Purpose:
     * The expected key algorithm and size of each role.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return one row per role
     */
    static List<Arguments> rolesWithTheirKeySizes() {
        return List.of(
                Arguments.of(AppleConnectionKeyRole.DEVICE_CA, "EC", 384),
                Arguments.of(AppleConnectionKeyRole.PROFILE_SIGNER, "RSA", 3072),
                Arguments.of(AppleConnectionKeyRole.FILEVAULT_ESCROW, "RSA", 3072),
                Arguments.of(AppleConnectionKeyRole.ABM_TOKEN, "RSA", 2048));
    }

    /**
     * Purpose:
     * The validity in years each role's certificate must have.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return one row per role
     */
    static List<Arguments> rolesWithTheirValidity() {
        return List.of(
                Arguments.of(AppleConnectionKeyRole.DEVICE_CA, 10),
                Arguments.of(AppleConnectionKeyRole.PROFILE_SIGNER, 5),
                Arguments.of(AppleConnectionKeyRole.FILEVAULT_ESCROW, 10),
                Arguments.of(AppleConnectionKeyRole.ABM_TOKEN, 5));
    }

    /**
     * Purpose:
     * The key usages each role's certificate must allow.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return one row per role
     */
    static List<Arguments> rolesWithTheirKeyUsages() {
        return List.of(
                Arguments.of(AppleConnectionKeyRole.DEVICE_CA, List.of(KEY_USAGE_KEY_CERT_SIGN, KEY_USAGE_CRL_SIGN)),
                Arguments.of(AppleConnectionKeyRole.PROFILE_SIGNER, List.of(KEY_USAGE_DIGITAL_SIGNATURE)),
                Arguments.of(AppleConnectionKeyRole.FILEVAULT_ESCROW, List.of(KEY_USAGE_KEY_ENCIPHERMENT)),
                Arguments.of(AppleConnectionKeyRole.ABM_TOKEN, List.of(KEY_USAGE_KEY_ENCIPHERMENT)));
    }

    /**
     * Purpose:
     * Generating the key pairs of a new connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Generating the key pairs of a new connection")
    class GenerateKeys {

        /**
         * Purpose:
         * Each pair has the algorithm and size of its role.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param role          the role of the pair
         * @param algorithm     the expected key algorithm
         * @param keySize       the expected key size in bits
         */
        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.connect.apple.helper.AppleConnectionKeyGeneratorUnitTest#rolesWithTheirKeySizes")
        @DisplayName("Each pair has the algorithm and key size of its role")
        void eachPair_hasTheAlgorithmAndSizeOfItsRole(AppleConnectionKeyRole role, String algorithm, int keySize) {
            // Arrange: the pair was generated for the class.

            // Act: the pair's certificate is read back.
            X509Certificate certificate = certificateOf(role);

            // Assert: the public key has the role's algorithm and size.
            PublicKey publicKey = certificate.getPublicKey();
            if (publicKey instanceof ECPublicKey ecPublicKey) {
                assertThat(algorithm).isEqualTo("EC");
                assertThat(ecPublicKey.getParams().getCurve().getField().getFieldSize()).isEqualTo(keySize);
            } else {
                assertThat(publicKey).isInstanceOf(RSAPublicKey.class);
                assertThat(algorithm).isEqualTo("RSA");
                assertThat(((RSAPublicKey) publicKey).getModulus().bitLength()).isEqualTo(keySize);
            }
        }

        /**
         * Purpose:
         * Each certificate is valid from the creation for the years of its role, and the stored expiry is
         * the certificate's.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param role          the role of the pair
         * @param validityYears the expected validity in years
         */
        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.connect.apple.helper.AppleConnectionKeyGeneratorUnitTest#rolesWithTheirValidity")
        @DisplayName("Each certificate is valid from the creation for the years of its role")
        void eachCertificate_isValidForTheYearsOfItsRole(AppleConnectionKeyRole role, int validityYears) {
            // Arrange: the pairs were generated at the fixed clock's instant.
            Instant expectedNotAfter = NOW.atZone(ZoneOffset.UTC).plusYears(validityYears).toInstant();

            // Act: the pair's certificate is read back.
            X509Certificate certificate = certificateOf(role);

            // Assert: it starts at the creation, ends after its years, and the stored expiry matches.
            assertThat(certificate.getNotBefore().toInstant()).isEqualTo(NOW);
            assertThat(certificate.getNotAfter().toInstant()).isEqualTo(expectedNotAfter);
            assertThat(notAfterOf(role)).isEqualTo(expectedNotAfter);
        }

        /**
         * Purpose:
         * Each certificate allows only the key usage of its role, as a critical extension.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param role          the role of the pair
         * @param keyUsages     the expected key usages
         */
        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.connect.apple.helper.AppleConnectionKeyGeneratorUnitTest#rolesWithTheirKeyUsages")
        @DisplayName("Each certificate allows only the key usage of its role")
        void eachCertificate_allowsOnlyTheKeyUsageOfItsRole(AppleConnectionKeyRole role, List<String> keyUsages) {
            // Arrange: the pair was generated for the class.

            // Act: the pair's certificate is read back.
            X509Certificate certificate = certificateOf(role);

            // Assert: exactly the role's usages are set, and a verifier must honour them.
            assertThat(keyUsagesOf(certificate)).containsExactlyElementsOf(keyUsages);
            assertThat(certificate.getCriticalExtensionOIDs()).contains(KEY_USAGE_OID, BASIC_CONSTRAINTS_OID);
        }

        /**
         * Purpose:
         * Only the device CA is a CA, and its path length 0 lets it issue the Macs' certificates but no
         * further CA.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param role the role of the pair
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(AppleConnectionKeyRole.class)
        @DisplayName("Only the device CA is a CA, with path length 0")
        void onlyTheDeviceCa_isACaWithPathLengthZero(AppleConnectionKeyRole role) {
            // Arrange: a CA certificate reports its path length, any other certificate -1.
            int expectedPathLength = -1;
            if (role == AppleConnectionKeyRole.DEVICE_CA) {
                expectedPathLength = 0;
            }

            // Act: the pair's certificate is read back.
            X509Certificate certificate = certificateOf(role);

            // Assert: the basic constraints match the role.
            assertThat(certificate.getBasicConstraints()).isEqualTo(expectedPathLength);
        }

        /**
         * Purpose:
         * Each certificate is self-signed and names the organization and the role.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param role the role of the pair
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(AppleConnectionKeyRole.class)
        @DisplayName("Each certificate is self-signed and names the organization and the role")
        void eachCertificate_isSelfSignedAndNamesTheOrganization(AppleConnectionKeyRole role) {
            // Arrange: the pair was generated for an organization whose name needs escaping.

            // Act: the pair's certificate is read back.
            X509Certificate certificate = certificateOf(role);

            // Assert: the subject holds the whole name and the role, and the certificate verifies with its key.
            assertThat(subjectValueOf(certificate, BCStyle.O)).isEqualTo(ORGANIZATION_NAME);
            assertThat(subjectValueOf(certificate, BCStyle.CN)).isEqualTo(role.getCommonName());
            assertThat(certificate.getIssuerX500Principal()).isEqualTo(certificate.getSubjectX500Principal());
            assertThatCode(() -> certificate.verify(certificate.getPublicKey())).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Each stored key is encrypted, decrypts to a PKCS#8 PEM, reads back and belongs to its certificate.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         * @param role the role of the pair
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(AppleConnectionKeyRole.class)
        @DisplayName("Each stored key is encrypted and reads back as the key of its certificate")
        void eachStoredKey_isEncryptedAndMatchesItsCertificate(AppleConnectionKeyRole role) {
            // Arrange: the stored key is the encryption service's output.
            String encryptedKey = encryptedKeyOf(connection, role);

            // Act: the key is decrypted and read as Ulak reads it when it uses it.
            String keyPem = aesEncryptionService.decrypt(encryptedKey);
            PrivateKey privateKey = appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED,
                    role.getLabel(), keyPem);

            // Assert: nothing of the plain key is stored, and the key belongs to the certificate.
            assertThat(encryptedKey).doesNotContain("PRIVATE KEY");
            assertThat(keyPem).startsWith("-----BEGIN PRIVATE KEY-----");
            assertThatCode(() -> appleCredentialHelper.ensureKeyMatchesCertificate(AppleCredentialSource.STORED,
                    role.getLabel(), privateKey, role.getLabel(), certificateOf(role))).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * The four pairs of a connection are distinct, so no key serves two roles.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The four pairs of a connection are distinct")
        void fourPairsOfAConnection_areDistinct() {
            // Arrange: the pairs were generated for the class.
            Set<PublicKey> publicKeys = new HashSet<>();
            Set<String> decryptedKeys = new HashSet<>();

            // Act: the public and private keys of every role are collected.
            for (AppleConnectionKeyRole role : AppleConnectionKeyRole.values()) {
                publicKeys.add(certificateOf(role).getPublicKey());
                decryptedKeys.add(aesEncryptionService.decrypt(encryptedKeyOf(connection, role)));
            }

            // Assert: four roles, four keys of each kind.
            assertThat(publicKeys).hasSize(4);
            assertThat(decryptedKeys).hasSize(4);
        }

        /**
         * Purpose:
         * Two connections never share a key, so no organization can act with another's.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Two connections never share a key")
        void twoConnections_neverShareAKey() {
            // Arrange: a second organization creates its connection.
            AppleConnection otherConnection = aConnection();

            // Act: its keys are generated.
            generator.generateKeys(otherConnection, ORGANIZATION_NAME);

            // Assert: no certificate and no key of one connection is the other's.
            for (AppleConnectionKeyRole role : AppleConnectionKeyRole.values()) {
                assertThat(certificatePemOf(otherConnection, role)).isNotEqualTo(certificatePemOf(connection, role));
                assertThat(aesEncryptionService.decrypt(encryptedKeyOf(otherConnection, role)))
                        .isNotEqualTo(aesEncryptionService.decrypt(encryptedKeyOf(connection, role)));
            }
        }

        /**
         * Purpose:
         * The text form of the connection prints no key, so a log line or an exception never leaks one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The connection's text form prints no key")
        void connectionText_printsNoKey() {
            // Arrange: the stored and the plain form of every key.
            List<String> secrets = new ArrayList<>();
            for (AppleConnectionKeyRole role : AppleConnectionKeyRole.values()) {
                secrets.add(encryptedKeyOf(connection, role));
                secrets.add(aesEncryptionService.decrypt(encryptedKeyOf(connection, role)));
            }

            // Act: the connection is turned into text, as a log line would.
            String connectionText = connection.toString();

            // Assert: none of them appears, nor any PEM.
            for (String secret : secrets) {
                assertThat(connectionText).doesNotContain(secret);
            }
            assertThat(connectionText).doesNotContain("-----BEGIN");
        }
    }
}
