package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages written just before a playbook request is refused.
 *
 * Bigger picture:
 * Read by {@link com.korur.oba.apps.kazan.compliance.validator.CompliancePlaybookValidator}, so every refusal leaves a
 * line that names the playbook and organization. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePlaybookExceptionLogConstant {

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
    private CompliancePlaybookExceptionLogConstant() {
    }

    // Logged when the organization has no live playbook with the requested ID.
    public static final String PLAYBOOK_NOT_FOUND = "Playbook not found: playbookId={}, organizationId={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    public static final String VERSION_OUTDATED = "Refused a change of playbook {} in organization {}: version {} "
            + "sent, {} stored";

    // Logged when a delete is refused because drills or vulnerabilities still use the playbook.
    public static final String PLAYBOOK_IN_USE = "Playbook in use: playbookId={}, organizationId={}, drillKeys={}, "
            + "vulnerabilityKeys={}";
}
