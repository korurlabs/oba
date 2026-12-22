package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Keys and values of the InstallEnterpriseApplication command and of the app manifest it carries, as
 * Apple's MDM protocol defines them.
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
}
