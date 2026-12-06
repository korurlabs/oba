package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages written when a control request is refused: an unknown
 * control, a duplicate name or a write based on an older version.
 *
 * Bigger picture:
 * Read by {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator}
 * and the control services right before they throw, so each refusal leaves a log line
 * with the IDs needed to trace it. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceControlExceptionLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     */
    private ComplianceControlExceptionLogConstant() {
    }

    // Logged when the organization has no control with the requested ID.
    public static final String CONTROL_NOT_FOUND = "Control not found: controlId={}, organizationId={}";

    // Logged when another control of the organization already has the requested name.
    public static final String CONTROL_NAME_DUPLICATE = "Control name already taken: name={}, organizationId={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    public static final String VERSION_OUTDATED = "Refused a change of control {} in organization {}: version {} "
            + "sent, {} stored";

    // Logged when a concurrent write took the name between the name check and the save.
    public static final String CONTROL_NAME_RACE_LOST = "Control name taken by a concurrent write: name={}, "
            + "organizationId={}, cause={}";
}
