package com.korur.oba.connect.apple.config;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.security.PrivateKey;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.AppleConstant;
import com.korur.oba.connect.apple.constant.config.AppleConfigLogConstant;
import com.korur.oba.connect.apple.dto.AppleAttestationRoot;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.properties.AppleProperties;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.validator.AppleConfigValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Configuration of the platform Apple values: Korur's MDM vendor pair and the public origin of the
 * device URLs. Every other Apple credential belongs to an organization's Apple connection.
 *
 * The values are read and checked once, at start: a value left empty turns its feature off and the
 * application starts, while a value that is set but unusable stops startup with a message naming the
 * environment key, so a broken deployment never runs with a vendor key that cannot sign or devices sent
 * to a wrong URL.
 */
@Configuration
@RequiredArgsConstructor
public class AppleConfig {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleConfig.class);

    private final AppleCredentialHelper appleCredentialHelper;
    private final AppleConfigValidator appleConfigValidator;
    private final LoggingService loggingService;

    /**
     * Creates the platform Apple properties bean.
     *
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = AppleConstant.PROPERTIES_PREFIX)
    public AppleProperties appleProperties() {
        return new AppleProperties();
    }

    /**
     * Reads and checks the platform Apple values once and holds them for the code that uses them.
     *
     * @param properties the bound platform values
     * @return the checked values
     * @throws IllegalStateException naming the environment key when a value is set but unusable
     */
    @Bean
    public ApplePlatformSettings applePlatformSettings(AppleProperties properties) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, AppleConfigLogConstant.CHECKING_PLATFORM_SETTINGS);
        // A vendor certificate without its key, or a key without its certificate, is a deployment mistake.
        appleConfigValidator.ensureMdmVendorPairComplete(properties);
        // Read the vendor certificate and key, each refused by its environment key when it cannot be read.
        X509Certificate mdmVendorCertificate = readMdmVendorCertificate(properties);
        PrivateKey mdmVendorKey = readMdmVendorKey(properties);
        // Prove the key belongs to the certificate, so an APNs request is never signed by a stray key.
        ensureMdmVendorKeyMatches(mdmVendorCertificate, mdmVendorKey);
        // The device origin must be an https origin with nothing after it.
        appleConfigValidator.ensureAcmeBaseUrlIsOrigin(properties);
        URI acmeBaseUrl = findAcmeBaseUrl(properties);
        ApplePlatformSettings settings = new ApplePlatformSettings(mdmVendorCertificate, mdmVendorKey, acmeBaseUrl);
        // Say at every start which parts are on, so a missing value shows before the first refusal.
        logPlatformState(settings);
        loggingService.observe(LOG_PREFIX, LogLayer.CONFIG, AppleConfigLogConstant.PLATFORM_SETTINGS_CHECKED,
                settings.isMdmVendorConfigured(), settings.isAcmeConfigured());
        return settings;
    }

    /**
     * Reads Apple's Enterprise Attestation Root CA, the only anchor a Mac's device attestation may chain
     * to. The certificate is public and bundled as DER; its fingerprint is checked so a replaced file
     * stops the start instead of trusting another root.
     *
     * @return the root
     * @throws IllegalStateException when the bundled file is missing, unreadable or another certificate
     */
    @Bean
    public AppleAttestationRoot appleAttestationRoot() {
        // Read the bundled DER.
        byte[] der = readAttestationRootFile();
        // Only Apple's root, by its fingerprint.
        appleConfigValidator.ensureAttestationRootIsApple(DigestUtils.sha256Hex(der));
        // Parse it once for every attestation.
        return new AppleAttestationRoot(parseAttestationRoot(der));
    }

    private static byte[] readAttestationRootFile() {
        try (InputStream input = new ClassPathResource(AppleAcmeConstant.ATTESTATION_ROOT_RESOURCE).getInputStream()) {
            return input.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(AppleConstant.ATTESTATION_ROOT_UNREADABLE, e);
        }
    }

    private static X509Certificate parseAttestationRoot(byte[] der) {
        try {
            return (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(der));
        } catch (CertificateException e) {
            throw new IllegalStateException(AppleConstant.ATTESTATION_ROOT_UNREADABLE, e);
        }
    }

    private X509Certificate readMdmVendorCertificate(AppleProperties properties) {
        // Left empty, the vendor identity is off; the pair check already refused a half-set pair.
        if (!properties.isMdmVendorCertificateSet()) {
            return null;
        }
        return appleCredentialHelper.readCertificate(AppleCredentialSource.CONFIGURATION,
                AppleConstant.ENV_MDM_VENDOR_CERTIFICATE, properties.getMdmVendorCertificate());
    }

    private PrivateKey readMdmVendorKey(AppleProperties properties) {
        // Left empty, the vendor identity is off; the pair check already refused a half-set pair.
        if (!properties.isMdmVendorKeySet()) {
            return null;
        }
        return appleCredentialHelper.readPrivateKey(AppleCredentialSource.CONFIGURATION,
                AppleConstant.ENV_MDM_VENDOR_KEY, properties.getMdmVendorKey());
    }

    private void ensureMdmVendorKeyMatches(X509Certificate mdmVendorCertificate, PrivateKey mdmVendorKey) {
        // Nothing to prove when the vendor identity is off.
        if (mdmVendorCertificate == null || mdmVendorKey == null) {
            return;
        }
        appleCredentialHelper.ensureKeyMatchesCertificate(AppleCredentialSource.CONFIGURATION,
                AppleConstant.ENV_MDM_VENDOR_KEY, mdmVendorKey, AppleConstant.ENV_MDM_VENDOR_CERTIFICATE,
                mdmVendorCertificate);
    }

    private URI findAcmeBaseUrl(AppleProperties properties) {
        // Left empty, the device paths are off.
        if (!properties.isAcmeBaseUrlSet()) {
            return null;
        }
        return URI.create(properties.getAcmeBaseUrl().strip());
    }

    private void logPlatformState(ApplePlatformSettings settings) {
        if (settings.isMdmVendorConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, AppleConfigLogConstant.MDM_VENDOR_ENABLED);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, AppleConfigLogConstant.MDM_VENDOR_DISABLED);
        }
        if (settings.isAcmeConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, AppleConfigLogConstant.ACME_ENABLED,
                    settings.getAcmeBaseUrl());
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, AppleConfigLogConstant.ACME_DISABLED);
        }
    }
}
