package com.korur.oba.apps.skills.agentwork.constant.scheduler;

/**
 * Purpose:
 * Holds the log messages of the job that queues the daily runs of the duties and checks their ended days, and of the
 * clear of the checked days. They carry ids, counts and times only, never the name or the goal of a duty.
 *
 * Bigger picture:
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
public final class AgentDutyRunSchedulerLogConstant {

    private AgentDutyRunSchedulerLogConstant() {
    }

    public static final String ENABLED =
            "Daily duty runs are turned on: due duties and unchecked ended days are looked for at cron {} in {}";
    public static final String DISABLED =
            "Daily duty runs are turned off: no duty is started or checked, and the checked days are cleared";
    public static final String DUTIES_FINDING = "Finding the active duties at {} UTC";
    public static final String ACTIVE_DUTIES_FOUND = "Found {} active duties at {} UTC";
    public static final String DUTIES_FOUND = "Found {} due duties among {} active ones at {} UTC";
    public static final String DUTIES_NOT_READ =
            "Daily duty runs: the duties due by {} were not read; the next minute reads them again";
    public static final String DUE_DUTIES_NOT_SELECTED =
            "Daily duty runs: the due duties at {} UTC were not selected; the next minute selects them again";
    public static final String RUNS_QUEUEING = "Queueing the daily runs of {} due duties";
    public static final String DUTY_FAILED =
            "Daily run of duty {} of organization {} not queued; the next minute tries again while its day lasts";
    public static final String RUN_COMPLETED = "Daily duty runs: {} duties asked, {} runs queued, {} duties failed";
    public static final String ENDED_DAYS_CHECKING = "Checking the ended day of {} active duties where it is unchecked";
    public static final String ENDED_DAY_CHECK_FAILED =
            "Ended day of duty {} of organization {} not checked; the next minute tries again";
    public static final String ENDED_DAYS_CHECKED =
            "Ended days of duties: {} duties checked, {} notices asked for, {} checks failed";
    public static final String CHECKED_DAYS_CLEARING =
            "Clearing the checked days of the duties, because the daily duty runs are turned off";
    public static final String CHECKED_DAYS_CLEARED = "Cleared the checked days of {} duties";
    public static final String CHECKED_DAYS_NOT_CLEARED =
            "Checked days of the duties not cleared; the next clear while the daily duty runs are off tries again";
}
