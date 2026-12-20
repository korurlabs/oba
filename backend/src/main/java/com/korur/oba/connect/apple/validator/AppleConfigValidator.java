package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.net.URI;
import java.net.URISyntaxException;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.AppleConstant;
import com.korur.oba.connect.apple.constant.validator.AppleConfigValidatorLogConstant;
import com.korur.oba.connect.apple.properties.AppleProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Stops startup on a platform Apple value that is set wrongly, so a deployment mistake shows at once and
 * not at the first device request or APNs request. Every message names the environment key, never the
 * value. A value left empty is not a mistake: it turns its feature off.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleConfigValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleConfigValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures the vendor certificate and its key are set together, because either alone signs nothing.
     *
     * @param properties the bound platform values
     * @throws IllegalStateException naming the key that is set and the one that is empty
     */
    public void ensureMdmVendorPairComplete(AppleProperties properties) {
        boolean certificateSet = properties.isMdmVendorCertificateSet();
        boolean keySet = properties.isMdmVendorKeySet();
        if (certificateSet && !keySet) {
            refuseIncompleteMdmVendorPair(AppleConstant.ENV_MDM_VENDOR_CERTIFICATE, AppleConstant.ENV_MDM_VENDOR_KEY);
        }
        if (keySet && !certificateSet) {
            refuseIncompleteMdmVendorPair(AppleConstant.ENV_MDM_VENDOR_KEY, AppleConstant.ENV_MDM_VENDOR_CERTIFICATE);
        }
    }

    /**
     * Ensures a set device origin is an https origin and nothing more: every device URL and the ACME
     * request url check append a path to it, so a path, query or fragment would put the devices on wrong
     * URLs, and user info would carry a credential into every URL a Mac receives.
     *
     * @param properties the bound platform values
     * @throws IllegalStateException naming the key when the origin is set but not an https origin
     */
    public void ensureAcmeBaseUrlIsOrigin(AppleProperties properties) {
        if (!properties.isAcmeBaseUrlSet()) {
            return;
        }
        if (isHttpsOrigin(properties.getAcmeBaseUrl().strip())) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AppleConfigValidatorLogConstant.ACME_BASE_URL_NOT_ORIGIN,
                AppleConstant.ENV_ACME_BASE_URL);
        throw new IllegalStateException(
                AppleConstant.ACME_BASE_URL_NOT_ORIGIN.formatted(AppleConstant.ENV_ACME_BASE_URL));
    }

    /**
     * Ensures the bundled attestation root is Apple's Enterprise Attestation Root CA, by its SHA-256
     * fingerprint, so a replaced file can never make another root the anchor of device attestations.
     *
     * @param fingerprint SHA-256 of the bundled DER, lowercase hex
     * @throws IllegalStateException when it is another certificate
     */
    public void ensureAttestationRootIsApple(String fingerprint) {
        if (AppleAcmeConstant.ATTESTATION_ROOT_SHA256.equals(fingerprint)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AppleConfigValidatorLogConstant.ATTESTATION_ROOT_FOREIGN,
                AppleAcmeConstant.ATTESTATION_ROOT_RESOURCE);
        throw new IllegalStateException(AppleConstant.ATTESTATION_ROOT_FOREIGN);
    }

    private void refuseIncompleteMdmVendorPair(String setKey, String emptyKey) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AppleConfigValidatorLogConstant.MDM_VENDOR_PAIR_INCOMPLETE,
                setKey, emptyKey);
        throw new IllegalStateException(AppleConstant.MDM_VENDOR_PAIR_INCOMPLETE.formatted(setKey, emptyKey));
    }

    private boolean isHttpsOrigin(String value) {
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException exception) {
            // rule-10-no-op -- reason: false makes the caller stop startup naming the key; the parser's
            // message quotes the value, so it is not kept.
            return false;
        }
        boolean https = AppleConstant.ACME_BASE_URL_SCHEME.equalsIgnoreCase(uri.getScheme());
        boolean hasHost = uri.getHost() != null;
        boolean hasNoPath = uri.getRawPath() != null && uri.getRawPath().isEmpty();
        boolean hasNoExtras = uri.getRawQuery() == null && uri.getRawFragment() == null
                && uri.getRawUserInfo() == null;
        return https && hasHost && hasNoPath && hasNoExtras;
    }
}
