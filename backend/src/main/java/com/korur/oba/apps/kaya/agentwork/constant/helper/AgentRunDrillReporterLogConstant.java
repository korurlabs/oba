package com.korur.oba.apps.kaya.agentwork.constant.helper;

/**
 * Log messages of the reports DRILL runs send to the compliance app.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunDrillReporterLogConstant {

    private AgentRunDrillReporterLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SESSION_END_REPORTED =
            "Drill run session end reported: runId={}, drillRunId={}, end={}, reason={}";
    public static final String SESSION_END_SKIPPED_DRILL_RUN_GONE =
            "Drill run session end not reported, the drill run is gone: runId={}, end={}";
    public static final String OPEN_STATE_IS_NO_END =
            "An agent run in an open state has not ended: state=%s";
}
