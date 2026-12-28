package com.korur.oba.apps.kaya.duty.constant.service;

/**
 * Purpose:
 * Holds the log messages of the duty services. They carry ids, versions, paging values and counts only, never the
 * name or the goal of a duty.
 *
 * Bigger picture:
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-28
 */
public final class DutyServiceLogConstant {

    private DutyServiceLogConstant() {
    }

    public static final String DUTY_READING = "Reading duty {}";
    public static final String DUTY_READ = "Read duty {}";
    public static final String DUTY_CREATING = "Creating a duty";
    public static final String DUTY_STORED = "Stored new duty {}";
    public static final String DUTY_CREATED = "Created duty {}";
    public static final String DUTY_UPDATING = "Updating duty {}";
    public static final String DUTY_UPDATED = "Updated duty {}";
    public static final String DUTY_SAVED = "Saved duty {}, approved by {} before, from version {} to {}";
    public static final String DUTIES_LISTING = "Listing duties, page {} with amount {}";
    public static final String DUTIES_LISTED = "Listed {} duties";
}
