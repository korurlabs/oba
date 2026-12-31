package com.korur.oba.apps.skills.duty.constant.service;

/**
 * Purpose:
 * Holds the log messages of the duty services. They carry ids, statuses, versions, weekly limits of ticket starts,
 * calendar days, paging values, counts and yes or no answers only, never the name or the goal of a duty.
 *
 * Bigger picture:
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
public final class DutyServiceLogConstant {

    private DutyServiceLogConstant() {
    }

    public static final String DUTY_READING = "Reading duty {}";
    public static final String DUTY_READ = "Read duty {}";
    public static final String DUTY_FINDING = "Finding duty {}";
    public static final String DUTY_LOOKED_UP = "Looked up duty {}, found: {}";
    public static final String DUTY_LOCKING = "Locking duty {}";
    public static final String DUTY_LOCK_ANSWERED = "Answered the lock of duty {}, locked: {}";
    public static final String DUTY_CREATING = "Creating a duty";
    public static final String DUTY_STORED = "Stored new duty {}, ticket starts per week: {}";
    public static final String DUTY_CREATED = "Created duty {}";
    public static final String DUTY_UPDATING = "Updating duty {}";
    public static final String DUTY_UPDATED = "Updated duty {}";
    public static final String DUTY_SAVED = "Saved duty {}, approved by {} before, from version {} to {}, "
            + "ticket starts per week from {} to {}";
    public static final String DUTY_STARTING = "Starting duty {}";
    public static final String DUTY_STARTED = "Started duty {}";
    public static final String DUTY_START_SAVED =
            "Saved the start of duty {}, approved by {} before, from version {} to {}";
    public static final String FIRST_DUE_DAY_SELECTING = "Selecting the first due day of duty {}";
    public static final String FIRST_DUE_DAY_SELECTED = "Selected the first due day of duty {}: {}";
    public static final String DUTY_ACTIVATING = "Activating duty {} with status {}";
    public static final String DUTY_ACTIVATED = "Activated duty {}, status {} before";
    public static final String DUTY_STOPPING = "Stopping duty {}";
    public static final String DUTY_STOPPED = "Stopped duty {}";
    public static final String DUTY_STOP_SAVED = "Saved the stop of duty {}, status {} before, from version {} to {}";
    public static final String DUTIES_LISTING = "Listing duties, page {} with amount {}";
    public static final String DUTIES_LISTED = "Listed {} duties";
    public static final String DUE_DUTIES_LISTING = "Listing the active duties of all organizations due by {}";
    public static final String DUE_DUTIES_LISTED = "Listed {} active duties due by {}";
    public static final String RUN_DAY_SETTLING = "Settling the run day {} of duty {}";
    public static final String RUN_DAY_SETTLE_ANSWERED = "Answered the settling of run day {} of duty {}, settled: {}";
    public static final String CHECKED_DAY_SETTLING = "Settling the checked day {} of duty {}";
    public static final String CHECKED_DAY_SETTLE_ANSWERED =
            "Answered the settling of checked day {} of duty {}, settled: {}";
    public static final String CHECKED_DAYS_CLEARING = "Clearing the checked days of the duties of all organizations";
    public static final String CHECKED_DAYS_CLEARED = "Cleared the checked days of {} duties";
}
