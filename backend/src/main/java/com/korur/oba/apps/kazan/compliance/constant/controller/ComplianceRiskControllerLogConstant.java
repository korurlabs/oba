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

    // Logged when a request to read one risk arrives.
    public static final String RISK_GET_REQUEST = "Received request to get risk";

    // Logged when a request to read one risk completes.
    public static final String RISK_GET_COMPLETED = "Get risk request completed";

    // Logged when a risk create request arrives.
    public static final String RISK_CREATE_REQUEST = "Received request to create risk";

    // Logged when a risk create request completes.
    public static final String RISK_CREATE_COMPLETED = "Create risk request completed";

    // Logged when a risk update request arrives.
    public static final String RISK_UPDATE_REQUEST = "Received request to update risk";

    // Logged when a risk update request completes.
    public static final String RISK_UPDATE_COMPLETED = "Update risk request completed";

    // Logged when a risk review request arrives.
    public static final String RISK_REVIEW_REQUEST = "Received request to review risk";

    // Logged when a risk review request completes.
    public static final String RISK_REVIEW_COMPLETED = "Review risk request completed";

    // Logged when a risk approval request arrives.
    public static final String RISK_APPROVE_REQUEST = "Received request to approve risk";

    // Logged when a risk approval request completes.
    public static final String RISK_APPROVE_COMPLETED = "Approve risk request completed";

    // Logged when a risk delete request arrives.
    public static final String RISK_DELETE_REQUEST = "Received request to delete risk";

    // Logged when a risk delete request completes.
    public static final String RISK_DELETE_COMPLETED = "Delete risk request completed";
}
