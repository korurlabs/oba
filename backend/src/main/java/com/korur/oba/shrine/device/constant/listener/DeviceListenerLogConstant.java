package com.korur.oba.shrine.device.constant.listener;

/**
 * Log messages of the device domain's event listeners. They name connections and incidents by id only.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceListenerLogConstant {

    private DeviceListenerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String APNS_CERTIFICATE_REJECTED_REPORTED =
            "Reported the refused push certificate: connectionId={}, outcome={}";
    public static final String APNS_CERTIFICATE_REJECTED_REPORT_FAILED =
            "Reporting the refused push certificate failed: connectionId={}";
}
