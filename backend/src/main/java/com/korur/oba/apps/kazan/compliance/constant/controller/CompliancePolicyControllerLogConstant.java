package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.CompliancePolicyController} writes when
 * a policy request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the policy endpoints free of inline string literals, and gives every
 * endpoint a matching request and completion line so a request can be traced from
 * start to end. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePolicyControllerLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private CompliancePolicyControllerLogConstant() {
    }

    // Logged when a policy list request arrives.
    public static final String POLICY_LIST_REQUEST = "Received request to list policies";

    // Logged when a policy list request completes.
    public static final String POLICY_LIST_COMPLETED = "List policies request completed";

    // Logged when a request to read one policy arrives.
    public static final String POLICY_GET_REQUEST = "Received request to get policy";

    // Logged when a request to read one policy completes.
    public static final String POLICY_GET_COMPLETED = "Get policy request completed";

    // Logged when a policy create request arrives.
    public static final String POLICY_CREATE_REQUEST = "Received request to create policy";

    // Logged when a policy create request completes.
    public static final String POLICY_CREATE_COMPLETED = "Create policy request completed";

    // Logged when a policy update request arrives.
    public static final String POLICY_UPDATE_REQUEST = "Received request to update policy";

    // Logged when a policy update request completes.
    public static final String POLICY_UPDATE_COMPLETED = "Update policy request completed";

    // Logged when a request to mark a policy reviewed arrives.
    public static final String POLICY_REVIEW_REQUEST = "Received request to review policy";

    // Logged when a request to mark a policy reviewed completes.
    public static final String POLICY_REVIEW_COMPLETED = "Review policy request completed";

    // Logged when a policy delete request arrives.
    public static final String POLICY_DELETE_REQUEST = "Received request to delete policy";

    // Logged when a policy delete request completes.
    public static final String POLICY_DELETE_COMPLETED = "Delete policy request completed";
}
