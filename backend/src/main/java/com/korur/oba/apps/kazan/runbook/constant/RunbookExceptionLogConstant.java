package com.korur.oba.apps.kazan.runbook.constant;

/**
 * Purpose:
 * Holds the log messages written just before a runbook request is refused.
 *
 * Bigger picture:
 * Read by {@link com.korur.oba.apps.kazan.runbook.validator.RunbookValidator}, so every refusal leaves a
 * line that names the runbook and organization. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
public final class RunbookExceptionLogConstant {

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
    private RunbookExceptionLogConstant() {
    }

    // Logged when the organization has no live runbook with the requested ID.
    public static final String RUNBOOK_NOT_FOUND = "Runbook not found: runbookId={}, organizationId={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    public static final String VERSION_OUTDATED = "Refused a change of runbook {} in organization {}: version {} "
            + "sent, {} stored";

    // Logged when a delete is refused because open drill tickets, vulnerabilities or playbooks still use the runbook.
    public static final String RUNBOOK_IN_USE = "Runbook in use: runbookId={}, organizationId={}, ticketKeys={}, "
            + "vulnerabilityKeys={}, playbookKeys={}";

    // Logged when a write names controls that are no controls of the organization.
    public static final String CONTROLS_NOT_FOUND = "Runbook controls not found: controlIds={}, organizationId={}";

    // Logged when a write names assets that are no active inventory assets of the organization.
    public static final String ASSETS_NOT_LINKABLE = "Runbook assets not linkable: assetIds={}, organizationId={}";
}
