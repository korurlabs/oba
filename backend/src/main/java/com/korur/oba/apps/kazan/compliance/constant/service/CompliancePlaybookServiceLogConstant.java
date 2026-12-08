package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages of the playbook command and query services.
 *
 * Bigger picture:
 * Every public service method logs what was asked at its start and the outcome at its end with these lines, so a
 * write or a surprising read can be traced to its request. Final with a private constructor, since it only holds
 * constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePlaybookServiceLogConstant {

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
    private CompliancePlaybookServiceLogConstant() {
    }

    // Logged when an admin starts to create a playbook.
    public static final String PLAYBOOK_CREATING = "Creating playbook: userId={}, organizationId={}";

    // Logged after a playbook is stored, with its key and number of steps.
    public static final String PLAYBOOK_CREATED = "Playbook created: id={}, organizationId={}, key={}, steps={}";

    // Logged when an admin starts to edit a playbook.
    public static final String PLAYBOOK_UPDATING = "Updating playbook: id={}, userId={}, organizationId={}";

    // Logged after a playbook is saved, with its number of steps.
    public static final String PLAYBOOK_UPDATED = "Playbook updated: id={}, organizationId={}, steps={}";

    // Logged when an admin starts to delete a playbook.
    public static final String PLAYBOOK_DELETING = "Deleting playbook: id={}, userId={}, organizationId={}";

    // Logged after a playbook is soft deleted.
    public static final String PLAYBOOK_DELETED = "Playbook deleted: id={}, organizationId={}";

    // Logged when the playbook list is asked for.
    public static final String PLAYBOOKS_LISTING = "Listing playbooks: organizationId={}";

    // Logged after the playbook list is read, with the number of rows.
    public static final String PLAYBOOKS_LISTED = "Playbooks listed: organizationId={}, count={}";

    // Logged when one playbook is asked for.
    public static final String PLAYBOOK_READING = "Reading playbook: id={}, organizationId={}";

    // Logged after one playbook is read.
    public static final String PLAYBOOK_READ = "Playbook read: id={}, organizationId={}";

    // Logged when the detail of a playbook is put together.
    public static final String PLAYBOOK_DETAIL_BUILDING = "Building playbook detail: id={}, organizationId={}";

    // Logged after the detail of a playbook is put together, with its number of steps.
    public static final String PLAYBOOK_DETAIL_BUILT = "Playbook detail built: id={}, organizationId={}, steps={}";

    // Logged when another domain asks for the keys of some playbooks.
    public static final String PLAYBOOK_KEYS_READING = "Reading playbook keys: organizationId={}, playbooks={}";

    // Logged after the keys of some playbooks are read, with how many are live playbooks of the organization.
    public static final String PLAYBOOK_KEYS_READ = "Playbook keys read: organizationId={}, found={}";
}
