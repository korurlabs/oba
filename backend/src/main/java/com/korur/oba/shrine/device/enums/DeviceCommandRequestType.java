package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * The kinds of MDM command Ulak queues for a Mac, each named after Apple's RequestType.
 *
 * Bigger picture:
 * The smallest set that enrolls a Mac, enforces the device baseline, escrows the FileVault key, reports
 * inventory and locks or erases a lost Mac. Backed by the PostgreSQL enum
 * shrine_device_command_request_type_enum; a new constant needs a migration that adds the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public enum DeviceCommandRequestType {

    // DeviceInformation: hardware, OS version and the Platform SSO user of the Mac.
    DEVICE_INFORMATION,

    // SecurityInfo: FileVault, firewall, SIP and Gatekeeper state.
    SECURITY_INFO,

    // InstalledApplicationList: the applications installed on the Mac.
    INSTALLED_APPLICATION_LIST,

    // InstallProfile: a configuration profile, such as a baseline profile or a fresh enrollment profile.
    INSTALL_PROFILE,

    // RemoveProfile: removes a profile; for the enrollment profile this unenrolls the Mac.
    REMOVE_PROFILE,

    // InstallEnterpriseApplication: an application package an organization requires, such as its login app.
    INSTALL_ENTERPRISE_APPLICATION,

    // DeviceLock: locks a lost Mac behind a PIN.
    DEVICE_LOCK,

    // EraseDevice: wipes the Mac.
    ERASE_DEVICE,

    // DeviceConfigured: releases a Mac waiting in Setup Assistant for its configuration.
    DEVICE_CONFIGURED,

    // DeclarativeManagement: turns on declarative management and sends the current sync tokens.
    DECLARATIVE_MANAGEMENT,

    // RotateFileVaultKey: replaces the FileVault recovery key and escrows the new one.
    ROTATE_FILEVAULT_KEY,

    // ProfileList: the configuration profiles installed on the Mac, asked with the daily inventory.
    PROFILE_LIST
}
