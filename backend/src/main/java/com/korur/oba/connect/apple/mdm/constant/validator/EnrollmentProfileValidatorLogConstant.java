package com.korur.oba.connect.apple.mdm.constant.validator;

/**
 * Log messages of the enrollment profile validator.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class EnrollmentProfileValidatorLogConstant {

    private EnrollmentProfileValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ACME_NOT_CONFIGURED =
            "No enrollment profile for Apple connection {}: the public device origin is not configured";
    public static final String APNS_TOPIC_MISSING =
            "No enrollment profile for Apple connection {}: it has no push topic yet";
}
