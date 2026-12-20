package com.korur.oba.connect.apple.constant.controller;

/**
 * Log messages of the MDM endpoints a Mac calls. They give ids, sizes and message types only, never
 * the body or the Mdm-Signature.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class UlakMdmControllerLogConstant {

    private UlakMdmControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CHECK_IN_REQUEST = "Received a device check-in: enrollmentId={}, bytes={}";
    public static final String CHECK_IN_COMPLETED = "Device check-in completed: enrollmentId={}, messageType={}";
    public static final String CONNECT_REQUEST = "Received a device connect: enrollmentId={}, bytes={}";
    public static final String CONNECT_COMPLETED = "Device connect completed: enrollmentId={}, status={}, commandSent={}";
}
