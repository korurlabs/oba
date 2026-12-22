package com.korur.oba.shrine.device.constant.validator;

/**
 * Log messages of the rules of retiring a Mac. They name ids and counts only.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceRetireValidatorLogConstant {

    private DeviceRetireValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String RETIREMENT_ALREADY_IN_PROGRESS =
            "Device retirement refused, one is already in progress: deviceId={}";
    public static final String RETIRE_BUDGET_SPENT = "Device retirement refused, budget spent: retirements={}, budget={}";
}
