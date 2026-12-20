package com.korur.oba.connect.apple.mdm.constant;

/**
 * Keys and fixed values of the enrollment profile a Mac installs to enroll in Ulak, named as Apple's
 * Configuration, com.apple.security.acme and com.apple.mdm payload references name them.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class EnrollmentProfileConstant {

    private EnrollmentProfileConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Device URLs ─────────────────────────────────────────────────────────
    // Every URL carries the connection id: it is the only way a Mac reaches its organization, and the
    // organization id never appears in a URL or a profile.
    public static final String ACME_DIRECTORY_URL_FORMAT = "%s/ulak/acme/%s/directory";
    public static final String MDM_CHECK_IN_URL_FORMAT = "%s/ulak/mdm/%s/checkin";
    public static final String MDM_SERVER_URL_FORMAT = "%s/ulak/mdm/%s/connect";

    // ── Common payload keys ─────────────────────────────────────────────────
    public static final String KEY_PAYLOAD_TYPE = "PayloadType";
    public static final String KEY_PAYLOAD_VERSION = "PayloadVersion";
    public static final String KEY_PAYLOAD_IDENTIFIER = "PayloadIdentifier";
    public static final String KEY_PAYLOAD_UUID = "PayloadUUID";
    public static final String KEY_PAYLOAD_DISPLAY_NAME = "PayloadDisplayName";
    public static final String KEY_PAYLOAD_DESCRIPTION = "PayloadDescription";
    public static final String KEY_PAYLOAD_CONTENT = "PayloadContent";
    public static final String KEY_PAYLOAD_SCOPE = "PayloadScope";
    public static final String KEY_PAYLOAD_REMOVAL_DISALLOWED = "PayloadRemovalDisallowed";
    public static final int PAYLOAD_VERSION = 1;

    // ── Profile ─────────────────────────────────────────────────────────────
    public static final String PROFILE_TYPE = "Configuration";
    // Stable, so a later RemoveProfile of the enrollment names it and a renewal profile replaces it.
    public static final String PROFILE_IDENTIFIER = "com.korur.ulak.enrollment";
    public static final String PROFILE_DISPLAY_NAME = "Ulak device management";
    public static final String PROFILE_DESCRIPTION = "Enrolls this Mac in your organization's device management.";
    // The profile manages the whole Mac, not one user.
    public static final String PROFILE_SCOPE = "System";

    // ── ACME payload: the hardware-bound device identity ────────────────────
    public static final String ACME_PAYLOAD_TYPE = "com.apple.security.acme";
    public static final String ACME_PAYLOAD_IDENTIFIER = "com.korur.ulak.enrollment.acme";
    public static final String ACME_PAYLOAD_DISPLAY_NAME = "Ulak device identity";
    public static final String KEY_DIRECTORY_URL = "DirectoryURL";
    public static final String KEY_CLIENT_IDENTIFIER = "ClientIdentifier";
    public static final String KEY_KEY_SIZE = "KeySize";
    public static final String KEY_KEY_TYPE = "KeyType";
    public static final String KEY_HARDWARE_BOUND = "HardwareBound";
    public static final String KEY_ATTEST = "Attest";
    public static final String KEY_SUBJECT = "Subject";
    // A P-384 key in the Secure Enclave: the key never leaves the Mac and attestation proves serial and UDID.
    public static final int ACME_KEY_SIZE = 384;
    public static final String ACME_KEY_TYPE = "ECSECPrimeRandom";
    // The request's subject only; issuance writes the attested serial into the certificate.
    public static final String SUBJECT_COMMON_NAME_OID = "CN";
    public static final String SUBJECT_COMMON_NAME = "Ulak Device Identity";

    // ── MDM payload ─────────────────────────────────────────────────────────
    public static final String MDM_PAYLOAD_TYPE = "com.apple.mdm";
    public static final String MDM_PAYLOAD_IDENTIFIER = "com.korur.ulak.enrollment.mdm";
    public static final String MDM_PAYLOAD_DISPLAY_NAME = "Ulak device management";
    public static final String KEY_SERVER_URL = "ServerURL";
    public static final String KEY_CHECK_IN_URL = "CheckInURL";
    public static final String KEY_TOPIC = "Topic";
    public static final String KEY_IDENTITY_CERTIFICATE_UUID = "IdentityCertificateUUID";
    public static final String KEY_SIGN_MESSAGE = "SignMessage";
    public static final String KEY_ACCESS_RIGHTS = "AccessRights";
    public static final String KEY_CHECK_OUT_WHEN_REMOVED = "CheckOutWhenRemoved";
    public static final String KEY_SERVER_CAPABILITIES = "ServerCapabilities";
    // Every right Apple defines (1 to 4096 together): Ulak inspects and installs profiles, locks, erases,
    // reads device, security and application inventory and installs applications.
    public static final int ACCESS_RIGHTS_ALL = 8191;
    // Lets the Mac escrow its bootstrap token through SetBootstrapToken; no per-user channel is offered.
    public static final String CAPABILITY_BOOTSTRAP_TOKEN = "com.apple.mdm.bootstraptoken";

    // ── Signing ─────────────────────────────────────────────────────────────
    public static final String SIGNATURE_ALGORITHM = "SHA256withRSA";
}
