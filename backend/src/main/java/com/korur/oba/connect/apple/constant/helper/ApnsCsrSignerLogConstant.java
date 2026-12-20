package com.korur.oba.connect.apple.constant.helper;

/**
 * Log messages of the APNs request signer. None names a key, the CSR or the signature.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ApnsCsrSignerLogConstant {

    private ApnsCsrSignerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CREATING_REQUEST = "Creating a vendor-signed APNs request";
    public static final String REQUEST_CREATED = "Created a vendor-signed APNs request, vendor chain of {} certificates";
    public static final String REQUEST_FAILED = "Creating the vendor-signed APNs request failed";
    public static final String FINDING_ISSUER = "Finding the bundled Apple certificate that issued: issuer {}";
    public static final String ISSUER_FOUND = "Found the issuing Apple certificate: subject {}";
    public static final String ISSUER_NOT_FOUND = "No bundled Apple certificate issued: issuer {}";
    public static final String CHECKING_VENDOR_CHAIN = "Checking the MDM vendor certificate chain";
    public static final String VENDOR_CHAIN_CHECKED = "The MDM vendor certificate chain ends at an Apple root";
    public static final String VENDOR_CHAIN_NOT_FOUND =
            "No bundled Apple certificate issued the MDM vendor certificate: issuer {}";
}
