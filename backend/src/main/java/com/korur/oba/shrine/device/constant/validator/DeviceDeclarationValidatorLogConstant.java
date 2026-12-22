package com.korur.oba.shrine.device.constant.validator;

/**
 * Log messages of the declaration refusals. They name the declaration and its type, never its payload.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceDeclarationValidatorLogConstant {

    private DeviceDeclarationValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DECLARATION_CLASS_UNKNOWN =
            "Refused a declaration whose type starts with no known declaration class: type={}";
    public static final String DECLARATION_NOT_FOUND =
            "Refused a request for a declaration the organization does not serve: declarationClass={}, identifier={}";
}
