package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the reads of a Mac's inventory. They name ids and kinds, never a reported value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
public final class DeviceInventoryQueryServiceLogConstant {

    private DeviceInventoryQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String INVENTORY_FINDING = "Finding the inventory: deviceId={}, kind={}";
    public static final String INVENTORY_FOUND = "Found the inventory: deviceId={}, kind={}, found={}";
    public static final String INVENTORIES_FINDING = "Finding the inventories: devices={}, kind={}";
    public static final String INVENTORIES_FOUND = "Found the inventories: devices={}, kind={}, found={}";
    public static final String STEP_STARTING = "Starting an inventory step: step={}";
    public static final String STEP_FINISHED = "Finished an inventory step: step={}";
}
