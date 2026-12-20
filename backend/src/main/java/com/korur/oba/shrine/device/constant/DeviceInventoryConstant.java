package com.korur.oba.shrine.device.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal

/**
 * Purpose:
 * The fields of a Mac's inventory answers that may be stored in shrine.device_inventory.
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
}
