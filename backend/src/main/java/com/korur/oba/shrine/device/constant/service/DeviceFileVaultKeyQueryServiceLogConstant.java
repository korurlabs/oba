package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the reads of which Macs have a FileVault key that counts. They name ids and counts, never
 * a key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceFileVaultKeyQueryServiceLogConstant {

    private DeviceFileVaultKeyQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String USABLE_KEYS_FINDING = "Finding the usable FileVault keys: organizationId={}, devices={}";
    public static final String USABLE_KEYS_FOUND =
            "Found the usable FileVault keys: organizationId={}, devices={}, usable={}";
    public static final String STEP_STARTING = "Starting a usable FileVault key step: step={}";
    public static final String STEP_FINISHED = "Finished a usable FileVault key step: step={}";
}
