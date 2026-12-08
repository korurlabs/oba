package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceDrillController}
 * writes when a drill request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the drill endpoints free of inline string literals, and gives every endpoint a matching request and
 * completion line so a request can be traced from start to end. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class ComplianceDrillControllerLogConstant {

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
    private ComplianceDrillControllerLogConstant() {
    }

    // Logged when a request to list the drills arrives.
    public static final String DRILL_LIST_REQUEST = "Received request to list drills";

    // Logged when a request to list the drills completes.
    public static final String DRILL_LIST_COMPLETED = "List drills request completed";

    // Logged when a request to read one drill arrives.
    public static final String DRILL_GET_REQUEST = "Received request to get drill";

    // Logged when a request to read one drill completes.
    public static final String DRILL_GET_COMPLETED = "Get drill request completed";

    // Logged when a drill create request arrives.
    public static final String DRILL_CREATE_REQUEST = "Received request to create drill";

    // Logged when a drill create request completes.
    public static final String DRILL_CREATE_COMPLETED = "Create drill request completed";

    // Logged when a drill update request arrives.
    public static final String DRILL_UPDATE_REQUEST = "Received request to update drill";

    // Logged when a drill update request completes.
    public static final String DRILL_UPDATE_COMPLETED = "Update drill request completed";

    // Logged when a drill delete request arrives.
    public static final String DRILL_DELETE_REQUEST = "Received request to delete drill";

    // Logged when a drill delete request completes.
    public static final String DRILL_DELETE_COMPLETED = "Delete drill request completed";
}
