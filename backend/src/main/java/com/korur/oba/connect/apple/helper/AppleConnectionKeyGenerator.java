package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.openssl.jcajce.JcaPKCS8Generator;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

// 3. Java SDK
import java.io.IOException;
import java.io.StringWriter;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Date;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConnectionKeyConstant;
import com.korur.oba.connect.apple.constant.helper.AppleConnectionKeyGeneratorLogConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionKeyRole;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

/**
 * Purpose:
 * Generates the key pairs of a new Apple connection: the device CA, the profile signer, the FileVault escrow
 * key and the Apple Business token key, each with a self-signed certificate.
 *
 * Bigger picture:
 * Every organization gets pairs of its own when its connection is created, so no organization shares a key
 * with another and no operator ever handles one. The roles, algorithms, validities and key usages are those
 * of {@link AppleConnectionKeyRole}. Each certificate's subject is the organization's name (O) with the
 * role's common name (CN), so an admin who sees the Apple Business certificate in Apple Business, or a
 * certificate on a Mac, can tell which organization and role it belongs to; the connection id does not
 * exist before the row is saved.
 *
 * Before a pair is stored, its PEMs are read back through {@link AppleCredentialHelper} exactly as they are
 * read when used, and the key is proven to belong to its certificate, so a pair that would fail later is
 * never stored. Private keys reach the entity only as {@link AESEncryptionService#encrypt} output of their
 * PKCS#8 PEM; certificates are stored as PEM with their expiry. Bouncy Castle is used as a provider instance
 * of its own and never registered with the JCA, so it cannot take over algorithm lookups of the rest of the
 * application.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleConnectionKeyGenerator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleConnectionKeyGenerator.class);
    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AppleCredentialHelper appleCredentialHelper;
    private final AESEncryptionService aesEncryptionService;
    private final LoggingService loggingService;
    private final Clock clock;

    /**
     * Purpose:
     * Generates the four key pairs of a new connection and stores them on it, the keys encrypted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connection       the new, unsaved connection of the organization
     * @param organizationName the organization's name, written into each certificate's subject
     * @throws InternalServerErrorException {@link ExceptionDomainAppleError#INT_APPLE_KEY_GENERATION_FAILED}
     *                                      when a pair cannot be generated, or
     *                                      {@link ExceptionDomainAppleError#INT_APPLE_STORED_CREDENTIAL_UNREADABLE}
     *                                      or
     *                                      {@link ExceptionDomainAppleError#INT_APPLE_STORED_KEY_CERTIFICATE_MISMATCH}
     *                                      when a generated pair does not read back
     */
    public void generateKeys(AppleConnection connection, String organizationName) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleConnectionKeyGeneratorLogConstant.GENERATING_KEYS,
                connection.getOrganizationId());
        // All four certificates are issued at the same second, so their validities count from the creation.
        Instant issuedAt = Instant.now(clock).truncatedTo(ChronoUnit.SECONDS);
        // Generate one pair per role, so a key stolen from one role can do nothing of another.
        GeneratedKeyPair deviceCa = generateKeyPair(AppleConnectionKeyRole.DEVICE_CA, organizationName, issuedAt);
        GeneratedKeyPair profileSigner = generateKeyPair(AppleConnectionKeyRole.PROFILE_SIGNER, organizationName,
                issuedAt);
        GeneratedKeyPair filevaultEscrow = generateKeyPair(AppleConnectionKeyRole.FILEVAULT_ESCROW,
                organizationName, issuedAt);
        GeneratedKeyPair abmToken = generateKeyPair(AppleConnectionKeyRole.ABM_TOKEN, organizationName, issuedAt);
        // Read every pair back as it is read when used, so a pair that would fail later is never stored.
        ensureReadsBack(deviceCa);
        ensureReadsBack(profileSigner);
        ensureReadsBack(filevaultEscrow);
        ensureReadsBack(abmToken);
        // Store the device CA.
        connection.setDeviceCaCertificate(deviceCa.certificatePem());
        connection.setDeviceCaKeyEncrypted(aesEncryptionService.encrypt(deviceCa.privateKeyPem()));
        connection.setDeviceCaNotAfter(deviceCa.notAfter());
        // Store the profile signer.
        connection.setProfileSigningCertificate(profileSigner.certificatePem());
        connection.setProfileSigningKeyEncrypted(aesEncryptionService.encrypt(profileSigner.privateKeyPem()));
        connection.setProfileSigningNotAfter(profileSigner.notAfter());
        // Store the FileVault escrow pair.
        connection.setFilevaultEscrowCertificate(filevaultEscrow.certificatePem());
        connection.setFilevaultEscrowKeyEncrypted(aesEncryptionService.encrypt(filevaultEscrow.privateKeyPem()));
        connection.setFilevaultEscrowNotAfter(filevaultEscrow.notAfter());
        // Store the Apple Business token pair; its certificate is what the admin uploads to Apple Business.
        connection.setAbmCertificate(abmToken.certificatePem());
        connection.setAbmKeyEncrypted(aesEncryptionService.encrypt(abmToken.privateKeyPem()));
        connection.setAbmNotAfter(abmToken.notAfter());
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleConnectionKeyGeneratorLogConstant.KEYS_GENERATED,
                connection.getOrganizationId());
    }

    private GeneratedKeyPair generateKeyPair(AppleConnectionKeyRole role, String organizationName,
                                             Instant issuedAt) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleConnectionKeyGeneratorLogConstant.GENERATING_KEY_PAIR,
                role.getLabel());
        Instant notAfter = issuedAt.atZone(ZoneOffset.UTC).plusYears(role.getValidityYears()).toInstant();
        try {
            // Generate the key: an elliptic curve key on its named curve, an RSA key of its size.
            KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance(role.getKeyAlgorithm(), BOUNCY_CASTLE);
            if (role.getCurveName() != null) {
                keyPairGenerator.initialize(new ECGenParameterSpec(role.getCurveName()), SECURE_RANDOM);
            } else {
                keyPairGenerator.initialize(role.getKeySize(), SECURE_RANDOM);
            }
            KeyPair keyPair = keyPairGenerator.generateKeyPair();

            // Self-sign a certificate naming the organization and the role, with the role's constraints and
            // key usage, both critical so a verifier that does not know them refuses the certificate.
            X500Name subject = new X500NameBuilder(BCStyle.INSTANCE)
                    .addRDN(BCStyle.O, organizationName)
                    .addRDN(BCStyle.CN, role.getCommonName())
                    .build();
            BigInteger serialNumber = new BigInteger(AppleConnectionKeyConstant.SERIAL_NUMBER_BITS,
                    SECURE_RANDOM).add(BigInteger.ONE);
            X509v3CertificateBuilder certificateBuilder = new JcaX509v3CertificateBuilder(subject, serialNumber,
                    Date.from(issuedAt), Date.from(notAfter), subject, keyPair.getPublic());
            BasicConstraints basicConstraints;
            if (role.isCertificateAuthority()) {
                // Path length 0: the CA issues the Macs' certificates and never another CA.
                basicConstraints = new BasicConstraints(0);
            } else {
                basicConstraints = new BasicConstraints(false);
            }
            certificateBuilder.addExtension(Extension.basicConstraints, true, basicConstraints);
            certificateBuilder.addExtension(Extension.keyUsage, true, new KeyUsage(role.getKeyUsage()));
            certificateBuilder.addExtension(Extension.subjectKeyIdentifier, false,
                    new JcaX509ExtensionUtils().createSubjectKeyIdentifier(keyPair.getPublic()));
            ContentSigner signer = new JcaContentSignerBuilder(role.getSignatureAlgorithm())
                    .setProvider(BOUNCY_CASTLE)
                    .setSecureRandom(SECURE_RANDOM)
                    .build(keyPair.getPrivate());
            X509Certificate certificate = new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE)
                    .getCertificate(certificateBuilder.build(signer));

            // Encode the certificate and the PKCS#8 key as PEM, the form they are stored and read in.
            StringWriter certificatePem = new StringWriter();
            try (JcaPEMWriter pemWriter = new JcaPEMWriter(certificatePem)) {
                pemWriter.writeObject(certificate);
            }
            StringWriter privateKeyPem = new StringWriter();
            try (JcaPEMWriter pemWriter = new JcaPEMWriter(privateKeyPem)) {
                pemWriter.writeObject(new JcaPKCS8Generator(keyPair.getPrivate(), null));
            }
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                    AppleConnectionKeyGeneratorLogConstant.KEY_PAIR_GENERATED, role.getLabel(), notAfter);
            return new GeneratedKeyPair(role, certificatePem.toString(), privateKeyPem.toString(), notAfter);
        } catch (GeneralSecurityException | OperatorCreationException | IOException exception) {
            // The exception names an algorithm or encoding fault and never a key, so it is logged in full.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER,
                    AppleConnectionKeyGeneratorLogConstant.KEY_PAIR_GENERATION_FAILED, exception, role.getLabel());
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_KEY_GENERATION_FAILED);
        }
    }

    private void ensureReadsBack(GeneratedKeyPair keyPair) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleConnectionKeyGeneratorLogConstant.CHECKING_READ_BACK,
                keyPair.role().getLabel());
        String certificateLabel = String.format(AppleConnectionKeyConstant.CERTIFICATE_LABEL_FORMAT,
                keyPair.role().getLabel());
        String privateKeyLabel = String.format(AppleConnectionKeyConstant.PRIVATE_KEY_LABEL_FORMAT,
                keyPair.role().getLabel());
        X509Certificate certificate = appleCredentialHelper.readCertificate(AppleCredentialSource.STORED,
                certificateLabel, keyPair.certificatePem());
        PrivateKey privateKey = appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED, privateKeyLabel,
                keyPair.privateKeyPem());
        appleCredentialHelper.ensureKeyMatchesCertificate(AppleCredentialSource.STORED, privateKeyLabel, privateKey,
                certificateLabel, certificate);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleConnectionKeyGeneratorLogConstant.READ_BACK_CHECKED,
                keyPair.role().getLabel());
    }

    /**
     * Purpose:
     * A generated pair between its generation and its storage: the certificate and the plain key as PEM.
     *
     * Bigger picture:
     * It never leaves the generator. Its text form names only the role and the expiry, so a log line or an
     * exception that prints it can never print the key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param role           the role of the pair
     * @param certificatePem the self-signed certificate as PEM
     * @param privateKeyPem  the plain private key as PKCS#8 PEM
     * @param notAfter       the certificate's expiry
     */
    private record GeneratedKeyPair(AppleConnectionKeyRole role, String certificatePem, String privateKeyPem,
                                    Instant notAfter) {

        @Override
        public String toString() {
            return "GeneratedKeyPair[role=" + role + ", notAfter=" + notAfter + "]";
        }
    }
}
