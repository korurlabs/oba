package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.CompliancePlaybookController}
 * writes when a playbook request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the playbook endpoints free of inline string literals, and gives every endpoint a matching request and
 * completion line so a request can be traced from start to end. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePlaybookControllerLogConstant {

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
    private CompliancePlaybookControllerLogConstant() {
    }

    // Logged when a request to list the playbooks arrives.
    public static final String PLAYBOOK_LIST_REQUEST = "Received request to list playbooks";

    // Logged when a request to list the playbooks completes.
    public static final String PLAYBOOK_LIST_COMPLETED = "List playbooks request completed";

    // Logged when a request to read one playbook arrives.
    public static final String PLAYBOOK_GET_REQUEST = "Received request to get playbook";

    // Logged when a request to read one playbook completes.
    public static final String PLAYBOOK_GET_COMPLETED = "Get playbook request completed";

    // Logged when a playbook create request arrives.
    public static final String PLAYBOOK_CREATE_REQUEST = "Received request to create playbook";

    // Logged when a playbook create request completes.
    public static final String PLAYBOOK_CREATE_COMPLETED = "Create playbook request completed";

    // Logged when a playbook update request arrives.
    public static final String PLAYBOOK_UPDATE_REQUEST = "Received request to update playbook";

    // Logged when a playbook update request completes.
    public static final String PLAYBOOK_UPDATE_COMPLETED = "Update playbook request completed";

    // Logged when a playbook delete request arrives.
    public static final String PLAYBOOK_DELETE_REQUEST = "Received request to delete playbook";

    // Logged when a playbook delete request completes.
    public static final String PLAYBOOK_DELETE_COMPLETED = "Delete playbook request completed";
}
