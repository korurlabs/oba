package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController} writes when
 * a risk request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the risk endpoints free of inline string literals, and gives every
 * endpoint a matching request and completion line so a request can be traced from
 * start to end. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceRiskControllerLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    private ComplianceRiskControllerLogConstant() {
    }

    // Logged when a risk list request arrives.
    public static final String RISK_LIST_REQUEST = "Received request to list risks";

    // Logged when a risk list request completes.
    public static final String RISK_LIST_COMPLETED = "List risks request completed";

    // Logged when a risk create request arrives.
    public static final String RISK_CREATE_REQUEST = "Received request to create risk";

    // Logged when a risk create request completes.
    public static final String RISK_CREATE_COMPLETED = "Create risk request completed";

    // Logged when a risk update request arrives.
    public static final String RISK_UPDATE_REQUEST = "Received request to update risk";

    // Logged when a risk update request completes.
    public static final String RISK_UPDATE_COMPLETED = "Update risk request completed";

    // Logged when a risk delete request arrives.
    public static final String RISK_DELETE_REQUEST = "Received request to delete risk";

    // Logged when a risk delete request completes.
    public static final String RISK_DELETE_COMPLETED = "Delete risk request completed";

    // Logged when a request to replace a risk's asset links arrives.
    public static final String RISK_ASSETS_REQUEST = "Received request to set risk assets";

    // Logged when a request to replace a risk's asset links completes.
    public static final String RISK_ASSETS_COMPLETED = "Set risk assets request completed";

    // Logged when a request to replace a risk's requirement links arrives.
    public static final String RISK_REQUIREMENTS_REQUEST = "Received request to set risk requirements";

    // Logged when a request to replace a risk's requirement links completes.
    public static final String RISK_REQUIREMENTS_COMPLETED = "Set risk requirements request completed";

    // Logged when a request to replace a risk's vulnerability links arrives.
    public static final String RISK_VULNERABILITIES_REQUEST = "Received request to set risk vulnerabilities";

    // Logged when a request to replace a risk's vulnerability links completes.
    public static final String RISK_VULNERABILITIES_COMPLETED = "Set risk vulnerabilities request completed";
}
