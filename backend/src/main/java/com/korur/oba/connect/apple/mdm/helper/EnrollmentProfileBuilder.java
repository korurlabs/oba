package com.korur.oba.connect.apple.mdm.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSDictionary;
import com.dd.plist.NSString;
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
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConnectionKeyConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionKeyRole;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.mdm.constant.EnrollmentProfileConstant;
import com.korur.oba.connect.apple.mdm.constant.helper.EnrollmentProfileBuilderLogConstant;
import com.korur.oba.connect.apple.mdm.validator.EnrollmentProfileValidator;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

/**
 * Purpose:
 * Builds the enrollment profile a Mac installs to enroll in Ulak and signs it with the connection's
 * profile signer.
 *
 * Bigger picture:
 * The profile holds two payloads. The ACME payload makes the Mac generate a P-384 key in its Secure
 * Enclave and obtain its identity certificate from the connection's ACME directory with device
 * attestation, bound to the enrollment's ClientIdentifier. The MDM payload names the connection's
 * check-in and command URLs and its push topic, uses that identity, and sets SignMessage so every
 * message carries a signature the server can verify behind the TLS-terminating proxy. Every URL carries
 * the connection id and starts with the configured public origin, never a request's host; the
 * organization id appears nowhere. No trusted root is installed, because the server, not the Mac,
 * verifies device certificates. The profile holds no secret: a replayed enrollment returns the same
 * profile, and attestation gates issuance. The profile sets PayloadRemovalDisallowed, which on macOS
 * 10.15 and later only stops the user removing a profile installed by hand; a Mac enrolled through
 * Automated Device Enrollment stays managed because its Apple Business Manager enrollment profile is not
 * MDM-removable. Either way the server ends an enrollment through an unenroll, which checks the Mac out.
 * The signed bytes are a CMS SignedData with the profile
 * encapsulated and the signer certificate included. Bouncy Castle is used as a provider instance of its
 * own and never registered with the JCA.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class EnrollmentProfileBuilder {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(EnrollmentProfileBuilder.class);
    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();

    private final ApplePlatformSettings applePlatformSettings;
    private final AppleCredentialHelper appleCredentialHelper;
    private final AESEncryptionService aesEncryptionService;
    private final EnrollmentProfileValidator enrollmentProfileValidator;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Builds and signs the enrollment profile of a connection for one enrollment request.
     *
     * @param connection       the Apple connection whose URLs, push topic and profile signer the profile uses
     * @param clientIdentifier the enrollment request's ClientIdentifier, which ACME issuance matches to
     *                         the serial recorded at enroll
     * @return the DER of the CMS SignedData holding the profile, served as application/x-apple-aspen-config
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_APPLE_ACME_NOT_CONFIGURED
     *         when the public device origin is not configured, STA_APPLE_APNS_TOPIC_MISSING when the
     *         connection has no push topic
     * @throws InternalServerErrorException INT_APPLE_ENROLLMENT_PROFILE_FAILED when signing fails, or a
     *                                      code of AppleCredentialHelper when the stored signer does not read
     */
    public byte[] buildSignedProfile(AppleConnection connection, String clientIdentifier) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.BUILDING_PROFILE,
                connection.getId());
        // Without the public origin no device URL can be written.
        enrollmentProfileValidator.ensureAcmeConfigured(connection);
        // Without the push topic the Mac could never be woken to fetch a command.
        enrollmentProfileValidator.ensureApnsTopicPresent(connection);
        // Every device URL starts with the configured origin, because behind the proxy a request's host is internal.
        String origin = applePlatformSettings.getAcmeBaseUrl().toString();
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
        // The MDM payload names the ACME payload as its identity by this UUID.
        String identityPayloadUuid = UUID.randomUUID().toString();
        // The Secure Enclave identity, issued by the connection's ACME directory.
        NSDictionary acmePayload = buildAcmePayload(origin, connection.getId(), clientIdentifier,
                identityPayloadUuid);
        // The management channel: the connection's URLs and topic, signed messages, every right.
        NSDictionary mdmPayload = buildMdmPayload(origin, connection.getId(), connection.getApnsTopic(),
                identityPayloadUuid);
        // The whole profile as the XML plist the Mac reads.
        byte[] profile = buildProfile(connection.getId(), acmePayload, mdmPayload);
        // Sign it with the connection's profile signer.
        byte[] signedProfile = signProfile(connection.getId(), profile, signerCertificate, signerKey);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.PROFILE_BUILT,
                connection.getId(), signedProfile.length);
        return signedProfile;
    }

    private NSDictionary buildAcmePayload(String origin, UUID connectionId, String clientIdentifier,
                                          String identityPayloadUuid) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.BUILDING_ACME_PAYLOAD,
                connectionId);
        NSDictionary payload = new NSDictionary();
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE, EnrollmentProfileConstant.ACME_PAYLOAD_TYPE);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER, EnrollmentProfileConstant.ACME_PAYLOAD_IDENTIFIER);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, identityPayloadUuid);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
                EnrollmentProfileConstant.ACME_PAYLOAD_DISPLAY_NAME);
        payload.put(EnrollmentProfileConstant.KEY_DIRECTORY_URL,
                String.format(EnrollmentProfileConstant.ACME_DIRECTORY_URL_FORMAT, origin, connectionId));
        payload.put(EnrollmentProfileConstant.KEY_CLIENT_IDENTIFIER, clientIdentifier);
        // The key is made and kept in the Secure Enclave, and Apple attests the Mac's serial and UDID.
        payload.put(EnrollmentProfileConstant.KEY_KEY_SIZE, EnrollmentProfileConstant.ACME_KEY_SIZE);
        payload.put(EnrollmentProfileConstant.KEY_KEY_TYPE, EnrollmentProfileConstant.ACME_KEY_TYPE);
        payload.put(EnrollmentProfileConstant.KEY_HARDWARE_BOUND, true);
        payload.put(EnrollmentProfileConstant.KEY_ATTEST, true);
        // Apple's subject shape: a list of relative names, each a list of type and value pairs.
        NSArray commonName = new NSArray(new NSString(EnrollmentProfileConstant.SUBJECT_COMMON_NAME_OID),
                new NSString(EnrollmentProfileConstant.SUBJECT_COMMON_NAME));
        payload.put(EnrollmentProfileConstant.KEY_SUBJECT, new NSArray(new NSArray(commonName)));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.ACME_PAYLOAD_BUILT,
                connectionId);
        return payload;
    }

    private NSDictionary buildMdmPayload(String origin, UUID connectionId, String apnsTopic,
                                         String identityPayloadUuid) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.BUILDING_MDM_PAYLOAD,
                connectionId);
        NSDictionary payload = new NSDictionary();
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE, EnrollmentProfileConstant.MDM_PAYLOAD_TYPE);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER, EnrollmentProfileConstant.MDM_PAYLOAD_IDENTIFIER);
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, UUID.randomUUID().toString());
        payload.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME,
                EnrollmentProfileConstant.MDM_PAYLOAD_DISPLAY_NAME);
        payload.put(EnrollmentProfileConstant.KEY_SERVER_URL,
                String.format(EnrollmentProfileConstant.MDM_SERVER_URL_FORMAT, origin, connectionId));
        payload.put(EnrollmentProfileConstant.KEY_CHECK_IN_URL,
                String.format(EnrollmentProfileConstant.MDM_CHECK_IN_URL_FORMAT, origin, connectionId));
        payload.put(EnrollmentProfileConstant.KEY_TOPIC, apnsTopic);
        payload.put(EnrollmentProfileConstant.KEY_IDENTITY_CERTIFICATE_UUID, identityPayloadUuid);
        // The proxy terminates TLS, so the Mac signs every message with its identity instead.
        payload.put(EnrollmentProfileConstant.KEY_SIGN_MESSAGE, true);
        payload.put(EnrollmentProfileConstant.KEY_ACCESS_RIGHTS, EnrollmentProfileConstant.ACCESS_RIGHTS_ALL);
        // A removed profile tells the server, which then ends the enrollment.
        payload.put(EnrollmentProfileConstant.KEY_CHECK_OUT_WHEN_REMOVED, true);
        payload.put(EnrollmentProfileConstant.KEY_SERVER_CAPABILITIES,
                new NSArray(new NSString(EnrollmentProfileConstant.CAPABILITY_BOOTSTRAP_TOKEN)));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.MDM_PAYLOAD_BUILT,
                connectionId);
        return payload;
    }

    private byte[] buildProfile(UUID connectionId, NSDictionary acmePayload, NSDictionary mdmPayload) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.BUILDING_PROFILE_PLIST,
                connectionId);
        NSDictionary profile = new NSDictionary();
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_TYPE, EnrollmentProfileConstant.PROFILE_TYPE);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_VERSION, EnrollmentProfileConstant.PAYLOAD_VERSION);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_IDENTIFIER, EnrollmentProfileConstant.PROFILE_IDENTIFIER);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_UUID, UUID.randomUUID().toString());
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_DISPLAY_NAME, EnrollmentProfileConstant.PROFILE_DISPLAY_NAME);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_DESCRIPTION, EnrollmentProfileConstant.PROFILE_DESCRIPTION);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_SCOPE, EnrollmentProfileConstant.PROFILE_SCOPE);
        // Stops the user removing a profile installed by hand; on macOS 10.15 and later it has no effect on a
        // Mac enrolled through Automated Device Enrollment, where the Apple Business Manager profile's
        // is_mdm_removable false keeps the Mac managed.
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_REMOVAL_DISALLOWED, true);
        profile.put(EnrollmentProfileConstant.KEY_PAYLOAD_CONTENT, new NSArray(acmePayload, mdmPayload));
        byte[] profileBytes = profile.toXMLPropertyList().getBytes(StandardCharsets.UTF_8);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.PROFILE_PLIST_BUILT,
                connectionId);
        return profileBytes;
    }

    private byte[] signProfile(UUID connectionId, byte[] profile, X509Certificate signerCertificate,
                               PrivateKey signerKey) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.SIGNING_PROFILE,
                connectionId);
        // The profile is encapsulated, so the Mac reads it from the signature, and the signer certificate
        // is included so the Mac can show who signed it.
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
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, EnrollmentProfileBuilderLogConstant.PROFILE_SIGNED,
                    connectionId);
            return signedProfile;
        } catch (GeneralSecurityException | OperatorCreationException | CMSException | IOException exception) {
            // The exception names an algorithm or encoding fault and never the key, so it is logged in full.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER,
                    EnrollmentProfileBuilderLogConstant.PROFILE_SIGNING_FAILED, exception, connectionId);
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_ENROLLMENT_PROFILE_FAILED);
        }
    }
}
