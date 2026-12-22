package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * Where one device profile stands on one Mac, after the last InstallProfile or RemoveProfile Ulak queued
 * for it.
 *
 * Bigger picture:
 * Backed by the PostgreSQL enum shrine_device_profile_install_status_enum; a new constant needs a
 * migration that adds the same value. A failed command keeps Apple's ErrorChain on the command row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public enum DeviceProfileInstallStatus {

    // InstallProfile is queued or sent; the Mac has not answered yet.
    INSTALL_PENDING,

    // The Mac acknowledged the InstallProfile; the target version is installed.
    INSTALLED,

    // The Mac answered the InstallProfile with an error; the version installed before stays.
    INSTALL_FAILED,

    // RemoveProfile is queued or sent; the Mac has not answered yet.
    REMOVE_PENDING,

    // The Mac acknowledged the RemoveProfile; no version is installed.
    REMOVED,

    // The Mac answered the RemoveProfile with an error; the installed version stays.
    REMOVE_FAILED
}
