package com.korur.oba.apps.kaya.agentwork.constant.scheduler;

/**
 * Purpose:
 * Holds the log messages of the job that queues the daily runs of the duties. They carry ids, counts and times only,
 * never the name or the goal of a duty.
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

    public static final String ENABLED = "Daily duty runs are turned on: due duties are looked for at cron {} in {}";
    public static final String DISABLED = "Daily duty runs are turned off: no duty is started by the server";
    public static final String DUTIES_FINDING = "Finding the active duties due by {}";
    public static final String DUTIES_FOUND = "Found {} active duties due by {}";
    public static final String DUTIES_NOT_READ =
            "Daily duty runs: the duties due by {} were not read; the next minute reads them again";
    public static final String RUNS_QUEUEING =
            "Queueing the daily runs of the due ones among {} active duties at {} UTC";
    public static final String DUTY_FAILED =
            "Daily run of duty {} of organization {} not queued; the next minute tries again while its day lasts";
    public static final String RUN_COMPLETED = "Daily duty runs: {} duties asked, {} runs queued, {} duties failed";
}
