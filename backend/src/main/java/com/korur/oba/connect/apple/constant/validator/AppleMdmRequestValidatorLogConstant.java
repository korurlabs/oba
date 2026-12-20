package com.korur.oba.connect.apple.constant.validator;

/**
 * Purpose:
 * Log messages of the resolution of a device path's Apple connection. They name the path, never a body.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class AppleMdmRequestValidatorLogConstant {

    private AppleMdmRequestValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTION_RESOLVING = "Resolving the Apple connection of device path {}";
    public static final String CONNECTION_RESOLVED = "Resolved the Apple connection of device path {}: found={}";
    public static final String MESSAGE_REFUSED = "Refused a device message: {}";
    public static final String STORED_COMMAND_UNREADABLE =
            "The stored payload of command {} of type {} is no readable plist dictionary";

    public static final String REASON_BINARY_PLIST = "binary property list";
    public static final String REASON_MALFORMED_XML = "malformed XML";
    public static final String REASON_ENTITY_DECLARATIONS = "document type with declarations of its own";
    public static final String REASON_TOO_DEEP = "nesting deeper than allowed";
    public static final String REASON_NOT_A_DICTIONARY = "not a property list dictionary";
    public static final String REASON_UNSUPPORTED_TYPE = "message type not handled";
    public static final String REASON_MISSING_KEY = "required key missing";
    public static final String REASON_BAD_VALUE = "value of the wrong type or too long";
}
