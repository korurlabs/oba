package com.korur.oba.connect.apple.properties;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.net.URI;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;

// 4. Internal

/**
 * The platform Apple values as checked at start: Korur's MDM vendor identity, which signs every
 * organization's APNs request, and the public origin of every device URL.
 *
 * Each part may be absent, which turns its feature off instead of stopping the application: without the
 * vendor pair no APNs request can be signed, and without the origin the device paths refuse every
 * request. A value that is set but unusable never reaches this class, because startup fails first.
 * The class has no toString on purpose, so the vendor key is never printed.
 */
public final class ApplePlatformSettings {

    private final X509Certificate mdmVendorCertificate;
    private final PrivateKey mdmVendorKey;
    private final URI acmeBaseUrl;

    /**
     * Holds checked values; pass null for a part that is not configured.
     *
     * @param mdmVendorCertificate the vendor certificate, or null
     * @param mdmVendorKey         the key of the vendor certificate, or null
     * @param acmeBaseUrl          the https origin of the device URLs, or null
     */
    public ApplePlatformSettings(X509Certificate mdmVendorCertificate, PrivateKey mdmVendorKey, URI acmeBaseUrl) {
        this.mdmVendorCertificate = mdmVendorCertificate;
        this.mdmVendorKey = mdmVendorKey;
        this.acmeBaseUrl = acmeBaseUrl;
    }

    /**
     * Tells whether APNs requests can be signed with the vendor identity.
     *
     * @return true when the vendor certificate and its key are set
     */
    public boolean isMdmVendorConfigured() {
        return mdmVendorCertificate != null && mdmVendorKey != null;
    }

    /**
     * Tells whether the device paths are on.
     *
     * @return true when the origin of the device URLs is set
     */
    public boolean isAcmeConfigured() {
        return acmeBaseUrl != null;
    }

    /**
     * Returns the vendor certificate.
     *
     * @return the certificate, or null when {@link #isMdmVendorConfigured()} is false
     */
    public X509Certificate getMdmVendorCertificate() {
        return mdmVendorCertificate;
    }

    /**
     * Returns the vendor key. Never logged.
     *
     * @return the key, or null when {@link #isMdmVendorConfigured()} is false
     */
    public PrivateKey getMdmVendorKey() {
        return mdmVendorKey;
    }

    /**
     * Returns the origin every device URL and the ACME request url check start with; never taken from a
     * request, because behind the proxy the api sees an internal address.
     *
     * @return the origin without a trailing slash, or null when {@link #isAcmeConfigured()} is false
     */
    public URI getAcmeBaseUrl() {
        return acmeBaseUrl;
    }
}
