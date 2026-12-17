package com.korur.oba.apps.kazan.playbook.constant;

/**
 * Purpose:
 * Holds the log messages written just before a playbook request is refused.
 *
 * Bigger picture:
 * Read by {@link com.korur.oba.apps.kazan.playbook.validator.PlaybookValidator}, so every refusal leaves a
 * line that names the playbook and organization. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
public final class PlaybookExceptionLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    private PlaybookExceptionLogConstant() {
    }

    // Logged when the organization has no live playbook with the requested ID.
    public static final String PLAYBOOK_NOT_FOUND = "Playbook not found: playbookId={}, organizationId={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    public static final String VERSION_OUTDATED = "Refused a change of playbook {} in organization {}: version {} "
            + "sent, {} stored";

    // Logged when the runbook IDs of a request name the same runbook more than once.
    public static final String RUNBOOK_DUPLICATE = "Playbook runbook listed twice: organizationId={}, runbookIds={}";

    // Logged when the runbook IDs of a request name runbooks that are no live runbooks of the organization.
    public static final String RUNBOOK_NOT_FOUND = "Playbook runbook not found: organizationId={}, runbookIds={}";

    // Logged when a delete is refused because open incident or drill tickets still use the playbook.
    public static final String PLAYBOOK_IN_USE = "Playbook in use: playbookId={}, organizationId={}, ticketKeys={}, alertRouteSystemKeys={}";

    // Logged when a write names controls that are no controls of the organization.
    public static final String CONTROLS_NOT_FOUND = "Playbook controls not found: controlIds={}, organizationId={}";
}
