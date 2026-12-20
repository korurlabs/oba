package com.korur.oba.connect.apple.properties;

// 1. Framework-level
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK

// 4. Internal

/**
 * The Apple values that belong to the platform rather than to an organization, bound from the prefix
 * "oba.integrations.apple". Every organization's own Apple credentials live in its Apple connection.
 *
 * Every key defaults to empty so the application starts without Ulak's device management. The values
 * are raw: {@link ApplePlatformSettings} holds them once they are checked at start, and code reads
 * that, never these strings.
 */
@Getter
@Setter
public class AppleProperties {

    // Korur's MDM vendor certificate, PEM raw or base64. Never logged; class has no toString on purpose.
    private String mdmVendorCertificate;

    // The private key of the MDM vendor certificate, PEM raw or base64. Never logged.
    private String mdmVendorKey;

    // The public https origin every device URL starts with, without a path.
    private String acmeBaseUrl;

    /**
     * Tells whether the vendor certificate is set.
     *
     * @return true when the certificate holds text
     */
    public boolean isMdmVendorCertificateSet() {
        return StringUtils.hasText(mdmVendorCertificate);
    }

    /**
     * Tells whether the vendor key is set.
     *
     * @return true when the key holds text
     */
    public boolean isMdmVendorKeySet() {
        return StringUtils.hasText(mdmVendorKey);
    }

    /**
     * Tells whether the device origin is set.
     *
     * @return true when the origin holds text
     */
    public boolean isAcmeBaseUrlSet() {
        return StringUtils.hasText(acmeBaseUrl);
    }
}
