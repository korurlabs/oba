package com.korur.oba.apps.kazan.runbook.constant.service;

/**
 * Purpose:
 * Holds the log messages of the runbook command and query services.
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
public final class RunbookServiceLogConstant {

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
    private RunbookServiceLogConstant() {
    }

    // Logged when an admin starts to create a runbook.
    public static final String RUNBOOK_CREATING = "Creating runbook: userId={}, organizationId={}";

    // Logged after a runbook is stored, with its key and number of steps.
    public static final String RUNBOOK_CREATED = "Runbook created: id={}, organizationId={}, key={}, steps={}";

    // Logged when an admin starts to edit a runbook.
    public static final String RUNBOOK_UPDATING = "Updating runbook: id={}, userId={}, organizationId={}";

    // Logged after a runbook is saved, with its number of steps.
    public static final String RUNBOOK_UPDATED = "Runbook updated: id={}, organizationId={}, steps={}";

    // Logged when an admin starts to delete a runbook.
    public static final String RUNBOOK_DELETING = "Deleting runbook: id={}, userId={}, organizationId={}";

    // Logged after a runbook is soft deleted.
    public static final String RUNBOOK_DELETED = "Runbook deleted: id={}, organizationId={}";

    // Logged when the runbook list is asked for.
    public static final String RUNBOOKS_LISTING = "Listing runbooks: organizationId={}";

    // Logged after the runbook list is read, with the number of rows.
    public static final String RUNBOOKS_LISTED = "Runbooks listed: organizationId={}, count={}";

    // Logged when one runbook is asked for.
    public static final String RUNBOOK_READING = "Reading runbook: id={}, organizationId={}";

    // Logged after one runbook is read.
    public static final String RUNBOOK_READ = "Runbook read: id={}, organizationId={}";

    // Logged when the detail of a runbook is put together.
    public static final String RUNBOOK_DETAIL_BUILDING = "Building runbook detail: id={}, organizationId={}";

    // Logged after the detail of a runbook is put together, with its number of steps.
    public static final String RUNBOOK_DETAIL_BUILT = "Runbook detail built: id={}, organizationId={}, steps={}, "
            + "controls={}, assets={}";

    // Logged when another domain asks for the keys of some runbooks.
    public static final String RUNBOOK_KEYS_READING = "Reading runbook keys: organizationId={}, runbooks={}";

    // Logged after the keys of some runbooks are read, with how many are live runbooks of the organization.
    public static final String RUNBOOK_KEYS_READ = "Runbook keys read: organizationId={}, found={}";

    // Logged when another domain asks for some runbooks in one read.
    public static final String RUNBOOKS_BY_IDS_READING = "Reading runbooks by ids: organizationId={}, runbooks={}";

    // Logged after some runbooks are read, with how many are live runbooks of the organization.
    public static final String RUNBOOKS_BY_IDS_READ = "Runbooks read by ids: organizationId={}, found={}";

    // Logged when another domain asks for the assets some runbooks act on.
    public static final String RUNBOOK_ASSETS_READING = "Reading runbook assets: organizationId={}, runbooks={}";

    // Logged after the assets of some runbooks are read, with how many distinct assets they act on.
    public static final String RUNBOOK_ASSETS_READ = "Runbook assets read: organizationId={}, assets={}";
}
