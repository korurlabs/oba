package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of device package storage and installation. They name ids, bundle identifiers, versions and
 * hashes only, never the manifest.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DevicePackageServiceLogConstant {

    private DevicePackageServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PACKAGE_SAVING = "Saving device package: identifier={}, bundleVersion={}";
    public static final String PACKAGE_SAVED =
            "Saved device package: packageId={}, identifier={}, bundleVersion={}, packageSha256={}";
    public static final String PACKAGE_SAVE_FINISHED = "Finished saving device package: packageId={}";
    public static final String PACKAGE_INSTALLING = "Queueing InstallEnterpriseApplication: deviceId={}, packageId={}";
    public static final String PACKAGE_COMMAND_QUEUED =
            "Queued package install: deviceId={}, packageId={}, commandId={}, packageSha256={}";
    public static final String MANIFEST_UNREADABLE = "Reading the stored manifest of device package {} failed";
    public static final String MANIFEST_NOT_DICTIONARY =
            "The stored manifest of device package {} is not a property list dictionary";
    public static final String COMPANY_PORTAL_SAVING = "Registering Company Portal: bundleVersion={}";
    public static final String COMPANY_PORTAL_SAVED = "Registered Company Portal: packageId={}, bundleVersion={}";
    public static final String MISSING_LISTING = "Listing Macs missing a package: identifier={}, limit={}";
    public static final String MISSING_LISTED = "Listed Macs missing a package: identifier={}, count={}";
    public static final String MISSING_INSTALLING =
            "Queueing a package unless already sent: deviceId={}, packageId={}";
    public static final String MISSING_ALREADY_SENT =
            "Skipped package install, the current file was already sent: deviceId={}, packageId={}";
    public static final String MISSING_INSTALLED =
            "Finished queueing a package unless already sent: deviceId={}, packageId={}, queued={}";
    public static final String STEP_STARTING = "Starting a device package step: step={}";
    public static final String STEP_FINISHED = "Finished a device package step: step={}";
}
