package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Keys and values of the InstallEnterpriseApplication command and of the app manifest it carries, as
 * Apple's MDM protocol defines them, and the values of registering and rolling out a package.
 *
 * Bigger picture:
 * One SHA-256 over the whole package, with the chunk size set to the package size, lets the Mac check the
 * file it downloaded against the hash the organization registered.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DevicePackageConstant {

    private DevicePackageConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String KEY_REQUEST_TYPE = "RequestType";
    public static final String KEY_MANIFEST = "Manifest";
    public static final String REQUEST_TYPE_INSTALL_ENTERPRISE_APPLICATION = "InstallEnterpriseApplication";

    public static final String MANIFEST_KEY_ITEMS = "items";
    public static final String MANIFEST_KEY_ASSETS = "assets";
    public static final String MANIFEST_KEY_METADATA = "metadata";
    public static final String MANIFEST_KEY_KIND = "kind";
    public static final String MANIFEST_KEY_URL = "url";
    public static final String MANIFEST_KEY_SHA256_SIZE = "sha256-size";
    public static final String MANIFEST_KEY_SHA256S = "sha256s";
    public static final String MANIFEST_KEY_BUNDLE_IDENTIFIER = "bundle-identifier";
    public static final String MANIFEST_KEY_BUNDLE_VERSION = "bundle-version";
    public static final String MANIFEST_KEY_TITLE = "title";
    public static final String MANIFEST_KEY_SIZE_IN_BYTES = "sizeInBytes";
    public static final String MANIFEST_KIND_SOFTWARE_PACKAGE = "software-package";
    public static final String MANIFEST_KIND_SOFTWARE = "software";

    // Company Portal carries Microsoft's Platform SSO extension, so every enrolled Mac gets it.
    public static final String COMPANY_PORTAL_IDENTIFIER = "com.microsoft.CompanyPortalMac";
    public static final String COMPANY_PORTAL_DISPLAY_NAME = "Company Portal";
    // One lock per organization and app, so parallel registrations of the app run one after the other.
    public static final String PACKAGE_LOCK_KEY = "ulak-package:%s:%s";

    // Admin API paths.
    public static final String DEVICE_PACKAGES_PATH = "/device-packages";
    public static final String COMPANY_PORTAL_PATH = "/company-portal";

    // Audit of a registered package; the manifest is left out, as it repeats the fields.
    public static final String AUDIT_ENTITY_TYPE = "DevicePackage";
    public static final String AUDIT_ACTION_PACKAGE_SAVED = "DEVICE_PACKAGE_SAVED";
    public static final String AUDIT_FIELD_IDENTIFIER = "identifier";
    public static final String AUDIT_FIELD_BUNDLE_VERSION = "bundleVersion";
    public static final String AUDIT_FIELD_PACKAGE_URL = "packageUrl";
    public static final String AUDIT_FIELD_PACKAGE_SHA256 = "packageSha256";
    public static final String AUDIT_FIELD_PACKAGE_SIZE_BYTES = "packageSizeBytes";

    // Request rules: the column sizes, an HTTPS address and a lowercase hex SHA-256.
    public static final int BUNDLE_VERSION_MAX = 64;
    public static final int PACKAGE_URL_MAX = 2048;
    public static final String PACKAGE_URL_REGEX = "^https://\\S+$";
    public static final String PACKAGE_SHA256_REGEX = "^[0-9a-f]{64}$";
    public static final String BUNDLE_VERSION_REQUIRED_MESSAGE = "Bundle version is required";
    public static final String BUNDLE_VERSION_SIZE_MESSAGE = "Bundle version must be at most 64 characters";
    public static final String PACKAGE_URL_REQUIRED_MESSAGE = "Package URL is required";
    public static final String PACKAGE_URL_FORMAT_MESSAGE = "Package URL must be an HTTPS address of at most 2048 characters";
    public static final String PACKAGE_SHA256_FORMAT_MESSAGE = "Package SHA-256 must be 64 lowercase hex characters";
    public static final String PACKAGE_SIZE_MESSAGE = "Package size must be a positive number of bytes";

    // The rollout runs every ten minutes, so a newly enrolled Mac gets Company Portal soon after enrollment;
    // the batch bounds one run and a Mac left out is found again in the next.
    public static final String ROLLOUT_CRON = "${scheduling.ulak-company-portal.cron:0 */10 * * * *}";
    public static final int ROLLOUT_BATCH_SIZE = 200;
}
