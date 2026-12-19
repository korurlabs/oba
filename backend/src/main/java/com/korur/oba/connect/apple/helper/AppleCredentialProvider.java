package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConstant;
import com.korur.oba.connect.apple.dto.internal.AppleCertificateExpiry;
import com.korur.oba.connect.apple.dto.internal.AppleKeyPair;
import com.korur.oba.connect.apple.enums.AppleCertificateRole;
import com.korur.oba.connect.apple.properties.AppleProperties;
import com.korur.oba.connect.apple.util.AppleCredentialUtil;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.apple.constant.helper.AppleCredentialProviderLogConstant.*;

/**
 * Holds the Apple and device credentials of Ulak, read and checked once at startup.
 *
 * The credentials arrive weeks apart, so each capability is on or off by itself: the device CA, the profile
 * signer, the FileVault escrow key, the APNs identity and the Apple Business Manager token. A capability whose
 * values are all blank is off and the application starts. A capability that is only partly set, or whose
 * value cannot be read, or whose key is not its certificate's, stops the start with a message that names the
 * environment key and never the value: running with a broken credential would fail later, on a Mac, where
 * the cause is hard to see.
 *
 * The Apple Business Manager token is only checked to be base64 here; decrypting it with its key is the work
 * of the client that opens the session with Apple.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class AppleCredentialProvider {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleCredentialProvider.class);

    private final UUID organizationId;
    private final String acmeBaseUrl;
    private final AppleKeyPair deviceCa;
    private final AppleKeyPair profileSigner;
    private final AppleKeyPair fileVaultEscrow;
    private final AppleKeyPair apnsIdentity;
    private final String apnsTopic;
    private final byte[] abmServerToken;
    private final PrivateKey abmTokenKey;
    private final List<AppleCertificateExpiry> certificateExpiries;

    public AppleCredentialProvider(AppleProperties properties, LoggingService loggingService) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, CREDENTIALS_LOADING);
        // The one organization whose Macs these credentials manage.
        this.organizationId = properties.getOrganizationId();
        // The origin Macs reach the ACME endpoints at, when set.
        this.acmeBaseUrl = readAcmeBaseUrl(properties);
        // Each certificate with its key, or nothing when its capability is off.
        this.deviceCa = readKeyPair(AppleCertificateRole.DEVICE_CA, properties.getDeviceCaCertificate(),
                properties.getDeviceCaKey());
        this.profileSigner = readKeyPair(AppleCertificateRole.PROFILE_SIGNING,
                properties.getProfileSigningCertificate(), properties.getProfileSigningKey());
        this.fileVaultEscrow = readKeyPair(AppleCertificateRole.FILEVAULT_ESCROW,
                properties.getFilevaultEscrowCertificate(), properties.getFilevaultEscrowKey());
        // A push needs the certificate, its key and the topic, so all three are set together.
        boolean apnsSet = AppleCredentialUtil.isGroupSet(buildApnsValues(properties));
        this.apnsIdentity = readKeyPair(AppleCertificateRole.APNS, properties.getApnsCertificate(),
                properties.getApnsPrivateKey());
        this.apnsTopic = selectApnsTopic(apnsSet, properties);
        // The Apple Business Manager token is useless without the key that decrypts it, so both are set together.
        boolean abmSet = AppleCredentialUtil.isGroupSet(buildAbmValues(properties));
        this.abmServerToken = readAbmServerToken(abmSet, properties);
        this.abmTokenKey = readAbmTokenKey(abmSet, properties);
        // The expiry of each configured certificate, so a renewal can be warned about in time.
        this.certificateExpiries = buildCertificateExpiries(deviceCa, profileSigner, fileVaultEscrow, apnsIdentity);
        // Say at every start which capabilities are on, and when their certificates expire.
        logCapabilities(loggingService);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, CREDENTIALS_LOADED);
    }

    /**
     * The one organization whose Macs these credentials manage, or null when none is configured. Whether a
     * request's organization may use them is answered by {@link AppleProperties#isEnabledFor}.
     */
    public UUID getOrganizationId() {
        return organizationId;
    }

    /**
     * The public https origin Macs reach the ACME endpoints at, or null when none is configured.
     */
    public String getAcmeBaseUrl() {
        return acmeBaseUrl;
    }

    /**
     * Tells whether device identity certificates can be issued.
     */
    public boolean isDeviceCaConfigured() {
        return deviceCa != null;
    }

    /**
     * The device CA certificate and key, or null when not configured. The key is never logged.
     */
    public AppleKeyPair getDeviceCa() {
        return deviceCa;
    }

    /**
     * Tells whether configuration profiles can be signed.
     */
    public boolean isProfileSigningConfigured() {
        return profileSigner != null;
    }

    /**
     * The profile signing certificate and key, or null when not configured. The key is never logged.
     */
    public AppleKeyPair getProfileSigner() {
        return profileSigner;
    }

    /**
     * Tells whether FileVault recovery keys can be escrowed and decrypted.
     */
    public boolean isFileVaultEscrowConfigured() {
        return fileVaultEscrow != null;
    }

    /**
     * The FileVault escrow certificate and key, or null when not configured. The key is never logged.
     */
    public AppleKeyPair getFileVaultEscrow() {
        return fileVaultEscrow;
    }

    /**
     * Tells whether Macs can be woken through APNs.
     */
    public boolean isApnsConfigured() {
        return apnsIdentity != null;
    }

    /**
     * The APNs push certificate and key, or null when not configured. The key is never logged.
     */
    public AppleKeyPair getApnsIdentity() {
        return apnsIdentity;
    }

    /**
     * The APNs topic of the push certificate, or null when APNs is not configured.
     */
    public String getApnsTopic() {
        return apnsTopic;
    }

    /**
     * Tells whether the Apple Business Manager token and its key are set.
     */
    public boolean isAbmConfigured() {
        return abmServerToken != null;
    }

    /**
     * A copy of the encrypted Apple Business Manager server token, or null when not configured.
     */
    public byte[] getAbmServerToken() {
        if (abmServerToken == null) {
            return null;
        }
        return abmServerToken.clone();
    }

    /**
     * The key that decrypts the Apple Business Manager server token, or null when not configured.
     */
    public PrivateKey getAbmTokenKey() {
        return abmTokenKey;
    }

    /**
     * The expiry of each configured certificate, in the order device CA, profile signing, FileVault escrow,
     * APNs; a capability that is off is left out.
     *
     * @return the expiries, never null
     */
    public List<AppleCertificateExpiry> getCertificateExpiries() {
        return certificateExpiries;
    }

    private static String readAcmeBaseUrl(AppleProperties properties) {
        // Blank leaves the ACME endpoints without an origin, so they stay off.
        String configured = properties.getAcmeBaseUrl();
        if (configured == null || configured.isBlank()) {
            return null;
        }
        return AppleCredentialUtil.readHttpsBaseUrl(AppleConstant.ENV_ACME_BASE_URL, configured);
    }

    private static AppleKeyPair readKeyPair(AppleCertificateRole role, String certificateValue, String keyValue) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put(role.getCertificateEnvKey(), certificateValue);
        values.put(role.getPrivateKeyEnvKey(), keyValue);
        // An unset pair turns its capability off.
        if (!AppleCredentialUtil.isGroupSet(values)) {
            return null;
        }
        X509Certificate certificate = AppleCredentialUtil.readCertificate(role.getCertificateEnvKey(),
                certificateValue);
        PrivateKey privateKey = AppleCredentialUtil.readPrivateKey(role.getPrivateKeyEnvKey(), keyValue);
        AppleCredentialUtil.ensureKeyMatchesCertificate(role.getPrivateKeyEnvKey(), privateKey,
                role.getCertificateEnvKey(), certificate);
        return new AppleKeyPair(role, certificate, privateKey);
    }

    private static Map<String, String> buildApnsValues(AppleProperties properties) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put(AppleConstant.ENV_APNS_CERTIFICATE, properties.getApnsCertificate());
        values.put(AppleConstant.ENV_APNS_PRIVATE_KEY, properties.getApnsPrivateKey());
        values.put(AppleConstant.ENV_APNS_TOPIC, properties.getApnsTopic());
        return values;
    }

    private static String selectApnsTopic(boolean apnsSet, AppleProperties properties) {
        // The topic is kept only together with the identity it belongs to.
        if (!apnsSet) {
            return null;
        }
        return properties.getApnsTopic().strip();
    }

    private static Map<String, String> buildAbmValues(AppleProperties properties) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put(AppleConstant.ENV_ABM_SERVER_TOKEN, properties.getAbmServerToken());
        values.put(AppleConstant.ENV_ABM_TOKEN_KEY, properties.getAbmTokenKey());
        return values;
    }

    private static byte[] readAbmServerToken(boolean abmSet, AppleProperties properties) {
        // Without the token no device list is read from Apple Business Manager.
        if (!abmSet) {
            return null;
        }
        return AppleCredentialUtil.readBase64(AppleConstant.ENV_ABM_SERVER_TOKEN, properties.getAbmServerToken());
    }

    private static PrivateKey readAbmTokenKey(boolean abmSet, AppleProperties properties) {
        // The key is read only together with the token it decrypts.
        if (!abmSet) {
            return null;
        }
        return AppleCredentialUtil.readPrivateKey(AppleConstant.ENV_ABM_TOKEN_KEY, properties.getAbmTokenKey());
    }

    private static List<AppleCertificateExpiry> buildCertificateExpiries(AppleKeyPair... keyPairs) {
        List<AppleCertificateExpiry> expiries = new ArrayList<>();
        // Add the expiry of every pair that is configured, in the order given.
        for (AppleKeyPair keyPair : keyPairs) {
            if (keyPair != null) {
                expiries.add(new AppleCertificateExpiry(keyPair.role(),
                        keyPair.certificate().getNotAfter().toInstant()));
            }
        }
        return List.copyOf(expiries);
    }

    private void logCapabilities(LoggingService loggingService) {
        // Name the organization, or say that none is set.
        if (organizationId != null) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, ORGANIZATION_CONFIGURED, organizationId);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, ORGANIZATION_NOT_CONFIGURED);
        }
        // Name each certificate that is configured with its expiry, and each that is not.
        List<AppleCertificateRole> configuredRoles = new ArrayList<>();
        for (AppleCertificateExpiry expiry : certificateExpiries) {
            configuredRoles.add(expiry.role());
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, CERTIFICATE_LOADED, expiry.role(), expiry.notAfter());
        }
        for (AppleCertificateRole role : AppleCertificateRole.values()) {
            if (!configuredRoles.contains(role)) {
                loggingService.info(LOG_PREFIX, LogLayer.HELPER, CERTIFICATE_NOT_CONFIGURED, role);
            }
        }
        // Say whether the Apple Business Manager token is there.
        if (abmServerToken != null) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, ABM_TOKEN_LOADED);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, ABM_TOKEN_NOT_CONFIGURED);
        }
    }
}
