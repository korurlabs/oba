package com.korur.oba.apps.kazan.runbook.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.runbook.controller.RunbookController}
 * writes when a runbook request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the runbook endpoints free of inline string literals, and gives every endpoint a matching request and
 * completion line so a request can be traced from start to end. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class RunbookControllerLogConstant {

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
    private RunbookControllerLogConstant() {
    }

    // Logged when a request to list the runbooks arrives.
    public static final String RUNBOOK_LIST_REQUEST = "Received request to list runbooks";

    // Logged when a request to list the runbooks completes.
    public static final String RUNBOOK_LIST_COMPLETED = "List runbooks request completed";

    // Logged when a request to read one runbook arrives.
    public static final String RUNBOOK_GET_REQUEST = "Received request to get runbook";

    // Logged when a request to read one runbook completes.
    public static final String RUNBOOK_GET_COMPLETED = "Get runbook request completed";

    // Logged when a runbook create request arrives.
    public static final String RUNBOOK_CREATE_REQUEST = "Received request to create runbook";

    // Logged when a runbook create request completes.
    public static final String RUNBOOK_CREATE_COMPLETED = "Create runbook request completed";

    // Logged when a runbook update request arrives.
    public static final String RUNBOOK_UPDATE_REQUEST = "Received request to update runbook";

    // Logged when a runbook update request completes.
    public static final String RUNBOOK_UPDATE_COMPLETED = "Update runbook request completed";

    // Logged when a runbook delete request arrives.
    public static final String RUNBOOK_DELETE_REQUEST = "Received request to delete runbook";

    // Logged when a runbook delete request completes.
    public static final String RUNBOOK_DELETE_COMPLETED = "Delete runbook request completed";
}
