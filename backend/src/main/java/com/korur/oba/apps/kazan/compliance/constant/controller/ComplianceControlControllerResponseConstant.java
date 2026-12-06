package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the response messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceControlController} returns to the client.
 *
 * Bigger picture:
 * Keeps the control endpoints free of inline string literals, so every control
 * response carries the same wording. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceControlControllerResponseConstant {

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
    private ComplianceControlControllerResponseConstant() {
    }

    // Returned with the control list.
    public static final String RESPONSE_CONTROL_LIST_RETRIEVED = "Controls retrieved successfully";

    // Returned with a newly created control.
    public static final String RESPONSE_CONTROL_CREATED = "Control created successfully";

    // Returned with an updated control.
    public static final String RESPONSE_CONTROL_UPDATED = "Control updated successfully";

    // Returned after a control's outcome is set.
    public static final String RESPONSE_CONTROL_OUTCOME_UPDATED = "Control outcome updated successfully";

    // Returned after a control's status is set.
    public static final String RESPONSE_CONTROL_STATUS_UPDATED = "Control status updated successfully";

    // Returned after a control's requirement links are replaced.
    public static final String RESPONSE_CONTROL_REQUIREMENTS_UPDATED = "Control requirements updated successfully";

    // Returned after the assets a control protects are replaced.
    public static final String RESPONSE_CONTROL_ASSETS_UPDATED = "Control assets updated successfully";

    // Returned after a control is deleted.
    public static final String RESPONSE_CONTROL_DELETED = "Control deleted successfully";
}
