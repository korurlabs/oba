package com.korur.oba.apps.kazan.runbook.constant.controller;

/**
 * Purpose:
 * Holds the success messages of the runbook endpoints.
 *
 * Bigger picture:
 * Returned in the message of the response envelope by
 * {@link com.korur.oba.apps.kazan.runbook.controller.RunbookController}. Final with a private
 * constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class RunbookControllerResponseConstant {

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
    private RunbookControllerResponseConstant() {
    }

    // Returned with the runbook list.
    public static final String RESPONSE_RUNBOOK_LIST_RETRIEVED = "Runbooks retrieved successfully";

    // Returned with one runbook read by its ID.
    public static final String RESPONSE_RUNBOOK_RETRIEVED = "Runbook retrieved successfully";

    // Returned after a runbook is created.
    public static final String RESPONSE_RUNBOOK_CREATED = "Runbook created successfully";

    // Returned after a runbook is updated.
    public static final String RESPONSE_RUNBOOK_UPDATED = "Runbook updated successfully";
}
