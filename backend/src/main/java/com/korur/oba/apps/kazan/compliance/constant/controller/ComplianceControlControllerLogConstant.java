package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceControlController} writes when a control
 * request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the control endpoints free of inline string literals, and gives every
 * endpoint a matching request and completion line so a request can be traced from
 * start to end. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceControlControllerLogConstant {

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
    private ComplianceControlControllerLogConstant() {
    }

    // Logged when a control list request arrives.
    public static final String CONTROL_LIST_REQUEST = "Received request to list controls";

    // Logged when a control list request completes.
    public static final String CONTROL_LIST_COMPLETED = "List controls request completed";

    // Logged when a control create request arrives.
    public static final String CONTROL_CREATE_REQUEST = "Received request to create control";

    // Logged when a control create request completes.
    public static final String CONTROL_CREATE_COMPLETED = "Create control request completed";

    // Logged when a control update request arrives.
    public static final String CONTROL_UPDATE_REQUEST = "Received request to update control";

    // Logged when a control update request completes.
    public static final String CONTROL_UPDATE_COMPLETED = "Update control request completed";

    // Logged when a request to set a control's outcome arrives.
    public static final String CONTROL_OUTCOME_REQUEST = "Received request to set control outcome";

    // Logged when a request to set a control's outcome completes.
    public static final String CONTROL_OUTCOME_COMPLETED = "Set control outcome request completed";

    // Logged when a request to set a control's status arrives.
    public static final String CONTROL_STATUS_REQUEST = "Received request to set control status";

    // Logged when a request to set a control's status completes.
    public static final String CONTROL_STATUS_COMPLETED = "Set control status request completed";

    // Logged when a request to replace a control's requirement links arrives.
    public static final String CONTROL_REQUIREMENTS_REQUEST = "Received request to set control requirements";

    // Logged when a request to replace a control's requirement links completes.
    public static final String CONTROL_REQUIREMENTS_COMPLETED = "Set control requirements request completed";

    // Logged when a request to replace the assets a control protects arrives.
    public static final String CONTROL_ASSETS_REQUEST = "Received request to set control assets";

    // Logged when a request to replace the assets a control protects completes.
    public static final String CONTROL_ASSETS_COMPLETED = "Set control assets request completed";

    // Logged when a control delete request arrives.
    public static final String CONTROL_DELETE_REQUEST = "Received request to delete control";

    // Logged when a control delete request completes.
    public static final String CONTROL_DELETE_COMPLETED = "Delete control request completed";
}
