package com.korur.oba.shrine.device.constant.validator;

/**
 * Log messages written just before a lock or erase is refused. They name the device and counts, never
 * the serial that was typed.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceActionValidatorLogConstant {

    private DeviceActionValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SERIAL_NUMBER_MISMATCH = "Device action refused, serial number mismatch: deviceId={}";
    public static final String ACTION_BUDGET_SPENT = "Device action refused, budget spent: actions={}, budget={}";
}
