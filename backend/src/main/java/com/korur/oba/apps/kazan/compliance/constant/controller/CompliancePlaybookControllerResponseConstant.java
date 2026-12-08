package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the success messages of the playbook endpoints.
 *
 * Bigger picture:
 * Returned in the message of the response envelope by
 * {@link com.korur.oba.apps.kazan.compliance.controller.CompliancePlaybookController}. Final with a private
 * constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePlaybookControllerResponseConstant {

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
    private CompliancePlaybookControllerResponseConstant() {
    }

    // Returned with the playbook list.
    public static final String RESPONSE_PLAYBOOK_LIST_RETRIEVED = "Playbooks retrieved successfully";

    // Returned with one playbook read by its ID.
    public static final String RESPONSE_PLAYBOOK_RETRIEVED = "Playbook retrieved successfully";

    // Returned after a playbook is created.
    public static final String RESPONSE_PLAYBOOK_CREATED = "Playbook created successfully";

    // Returned after a playbook is updated.
    public static final String RESPONSE_PLAYBOOK_UPDATED = "Playbook updated successfully";
}
