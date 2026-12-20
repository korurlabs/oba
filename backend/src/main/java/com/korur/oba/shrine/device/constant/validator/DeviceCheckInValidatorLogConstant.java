package com.korur.oba.shrine.device.constant.validator;

/**
 * Log messages of the check-in refusals. They name the enrollment and the rule, never a value of the
 * message, because a message carries the Mac's push token and push magic.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceCheckInValidatorLogConstant {

    private DeviceCheckInValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String MESSAGE_REFUSED = "Refused a device check-in: enrollmentId={}, messageType={}, rule={}";
    public static final String REPORT_REFUSED =
            "Refused a command report on no command awaiting it: enrollmentId={}, status={}, commandUuid={}";
    public static final String USER_CHANNEL_REFUSED = "Refused a user channel check-in: enrollmentId={}, messageType={}";

    public static final String RULE_DEVICE_MISSING = "device missing or deleted";
    public static final String RULE_ENROLLMENT_MISSING = "enrollment missing, of another device or inactive";
    public static final String RULE_STATUS = "enrollment status does not allow the message";
    public static final String RULE_TOPIC = "topic differs from the connection's push topic";
    public static final String RULE_IDENTITY = "serial number or UDID differs from the attested values";
    public static final String RULE_RENEWED_ENROLLMENT = "renewed enrollment not active or of another Mac";
}
