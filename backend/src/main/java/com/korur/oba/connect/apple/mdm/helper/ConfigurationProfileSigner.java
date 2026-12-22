package com.korur.oba.connect.apple.mdm.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;

// 3. Java SDK
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.cert.X509Certificate;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConnectionKeyConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionKeyRole;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.mdm.constant.EnrollmentProfileConstant;
import com.korur.oba.connect.apple.mdm.constant.helper.ConfigurationProfileSignerLogConstant;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

/**
 * Purpose:
 * Signs a configuration profile with the profile signer of an Apple connection.
 *
 * Bigger picture:
 * Every profile Ulak sends a Mac is signed by the connection's profile signer, a key that signs only.
 * The CMS SignedData encapsulates the profile and includes the signer certificate. The key is decrypted
 * only in memory for one signature; Bouncy Castle is a provider instance of its own, never registered.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class ConfigurationProfileSigner {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ConfigurationProfileSigner.class);
    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();

    private final AppleCredentialHelper appleCredentialHelper;
    private final AESEncryptionService aesEncryptionService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Signs a profile with the connection's profile signer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param connection the Apple connection whose profile signer signs
     * @param profile    the profile as the XML property list bytes the Mac reads
     * @return the DER of the CMS SignedData holding the profile
     * @throws InternalServerErrorException INT_APPLE_PROFILE_SIGNING_FAILED when signing fails, or a code of
     *                                      AppleCredentialHelper when the stored signer does not read
     */
    public byte[] sign(AppleConnection connection, byte[] profile) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ConfigurationProfileSignerLogConstant.SIGNING_PROFILE,
                connection.getId());
        // The profile signer's certificate travels inside the signature.
        X509Certificate signerCertificate = appleCredentialHelper.readCertificate(AppleCredentialSource.STORED,
                String.format(AppleConnectionKeyConstant.CERTIFICATE_LABEL_FORMAT,
                        AppleConnectionKeyRole.PROFILE_SIGNER.getLabel()),
                connection.getProfileSigningCertificate());
        // The signer key is decrypted only in memory, for this signature.
        PrivateKey signerKey = appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED,
                String.format(AppleConnectionKeyConstant.PRIVATE_KEY_LABEL_FORMAT,
                        AppleConnectionKeyRole.PROFILE_SIGNER.getLabel()),
                aesEncryptionService.decrypt(connection.getProfileSigningKeyEncrypted()));
        try {
            ContentSigner contentSigner = new JcaContentSignerBuilder(EnrollmentProfileConstant.SIGNATURE_ALGORITHM)
                    .setProvider(BOUNCY_CASTLE)
                    .build(signerKey);
            CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
            generator.addSignerInfoGenerator(new JcaSignerInfoGeneratorBuilder(
                    new JcaDigestCalculatorProviderBuilder().setProvider(BOUNCY_CASTLE).build())
                    .build(contentSigner, signerCertificate));
            generator.addCertificates(new JcaCertStore(List.of(signerCertificate)));
            CMSSignedData signedData = generator.generate(new CMSProcessableByteArray(profile), true);
            byte[] signedProfile = signedData.getEncoded();
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ConfigurationProfileSignerLogConstant.PROFILE_SIGNED,
                    connection.getId(), signedProfile.length);
            return signedProfile;
        } catch (GeneralSecurityException | OperatorCreationException | CMSException | IOException exception) {
            // The exception names an algorithm or encoding fault and never the key, so it is logged in full.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER,
                    ConfigurationProfileSignerLogConstant.PROFILE_SIGNING_FAILED, exception, connection.getId());
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_PROFILE_SIGNING_FAILED);
        }
    }
}
