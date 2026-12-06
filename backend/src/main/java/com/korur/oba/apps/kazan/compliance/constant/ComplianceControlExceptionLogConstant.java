package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Log message constants for control exception paths.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceControlExceptionLogConstant {

    private ComplianceControlExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for a control the organization does not have.
     */
    public static final String CONTROL_NOT_FOUND = "Control not found: controlId={}, organizationId={}";

    /**
     * Log message for a key the organization has no control for.
     */

    /**
     * Log message for a name another control of the organization already has.
     */
    public static final String CONTROL_NAME_DUPLICATE = "Control name already taken: name={}, organizationId={}";

    /**
     * Log message for a write that names another version than the stored one.
     */
    public static final String VERSION_OUTDATED = "Refused a change of control {} in organization {}: version {} "
            + "sent, {} stored";

    /**
     * Log message for a name that a concurrent write took after the name check.
     */
    public static final String CONTROL_NAME_RACE_LOST = "Control name taken by a concurrent write: name={}, "
            + "organizationId={}, cause={}";
}
