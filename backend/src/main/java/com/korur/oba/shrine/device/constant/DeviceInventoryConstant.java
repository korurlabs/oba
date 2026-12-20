package com.korur.oba.shrine.device.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal

/**
 * Purpose:
 * The fields of a Mac's inventory answers that may be stored in shrine.device_inventory, and the
 * bounds a reported value must keep to be stored.
 *
 * Bigger picture:
 * A SecurityInfo answer carries secrets beside the security state: the escrowed FileVault recovery key
 * (FDE_PersonalRecoveryKeyCMS), the bootstrap token and the push and unlock tokens. Inventory stores an
 * allowlist of named fields and drops everything else before the insert, so a field Apple adds later
 * is never stored by accident, and the recovery key is stored only in shrine.device_filevault_keys
 * through DeviceFileVaultKeyService. A nested field is named by its path, parent first, joined by a dot.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceInventoryConstant {

    private DeviceInventoryConstant() {
        // Private constructor to prevent instantiation
    }

    /** SecurityInfo fields Kazan's device rule reads: FileVault, firewall and System Integrity Protection. */
    public static final Set<String> SECURITY_INFO_ALLOWED_FIELDS = Set.of(
            "FDE_Enabled",
            "FirewallSettings.FirewallEnabled",
            "SystemIntegrityProtectionEnabled");

    // DeviceInformation fields the inventory keeps, by Apple's query name; they mirror the device row.
    public static final String FIELD_SERIAL_NUMBER = "SerialNumber";
    public static final String FIELD_UDID = "UDID";
    public static final String FIELD_MODEL = "Model";
    public static final String FIELD_OS_VERSION = "OSVersion";
    public static final String FIELD_BUILD_VERSION = "BuildVersion";
    public static final String FIELD_DEVICE_NAME = "DeviceName";

    // The longest value each device column holds; a longer reported value keeps the stored one.
    public static final int UDID_MAX_LENGTH = 64;
    public static final int MODEL_MAX_LENGTH = 100;
    public static final int OS_VERSION_MAX_LENGTH = 32;
    public static final int DEVICE_NAME_MAX_LENGTH = 255;

    // The longest text value kept from a SecurityInfo field; the allowlisted fields are flags and short states.
    public static final int SECURITY_VALUE_MAX_LENGTH = 255;
}
