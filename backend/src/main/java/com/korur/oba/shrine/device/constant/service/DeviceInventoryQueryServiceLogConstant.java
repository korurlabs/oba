package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the reads of a Mac's inventory. They name ids and kinds, never a reported value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class DeviceInventoryQueryServiceLogConstant {

    private DeviceInventoryQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String INVENTORY_FINDING = "Finding the inventory: deviceId={}, kind={}";
    public static final String INVENTORY_FOUND = "Found the inventory: deviceId={}, kind={}, found={}";
}
