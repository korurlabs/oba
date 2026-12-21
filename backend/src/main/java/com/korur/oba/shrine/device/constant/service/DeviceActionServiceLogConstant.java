package com.korur.oba.shrine.device.constant.service;

/**
 * Log messages of locking and erasing a Mac. They name ids and counts, never the reason, message or PIN.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceActionServiceLogConstant {

    private DeviceActionServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String LOCKING = "Locking device: deviceId={}";
    public static final String LOCKED =
            "Queued device lock: deviceId={}, commandUuid={}, ownerEmails={}";
    public static final String ERASING = "Erasing device: deviceId={}";
    public static final String ERASED =
            "Queued device erase: deviceId={}, commandUuid={}, ownerEmails={}";
    public static final String OWNER_EMAILS_QUEUEING = "Queueing owner emails: deviceId={}, template={}, owners={}";
    public static final String OWNER_EMAILS_QUEUED = "Queued owner emails: deviceId={}, template={}, count={}";
}
