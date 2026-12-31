package com.korur.oba.apps.skills.agentwork.constant.service;

/**
 * Purpose:
 * Holds the log messages of the service that queues the daily run of a duty and checks its ended day. They carry ids, a
 * calendar day and yes or no answers only, never the name or the goal of a duty.
 *
 * Bigger picture:
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
public final class AgentDutyRunServiceLogConstant {

    private AgentDutyRunServiceLogConstant() {
    }

    public static final String DAILY_RUN_QUEUING = "Queuing the daily run of a duty: organizationId={}, dutyId={}";
    public static final String DAILY_RUN_ANSWERED =
            "Daily run of a duty handled: organizationId={}, dutyId={}, queued={}";
    public static final String DUTY_FINDING = "Finding a duty under its lock: dutyId={}";
    public static final String DUTY_LOOKED_UP = "Duty looked up under its lock: dutyId={}, found={}";
    public static final String START_CHECKING = "Checking whether a duty may start its daily run: dutyId={}";
    public static final String START_CHECKED = "Daily start of a duty checked: dutyId={}, mayStart={}";
    public static final String OWNER_FINDING = "Finding the person the agent of a duty runs for: dutyId={}";
    public static final String OWNER_LOOKED_UP = "Person the agent of a duty runs for found: dutyId={}, ownerUserId={}";
    public static final String RUN_STORING = "Storing the daily run of a duty: dutyId={}, day={}";
    public static final String RUN_NOT_STORED = "Daily run of a duty not stored: dutyId={}, day={}";
    public static final String DAILY_RUN_QUEUED =
            "Daily run of a duty queued: runId={}, organizationId={}, dutyId={}, agentUserId={}, day={}";
    public static final String ENDED_DAY_CHECKING =
            "Checking the ended day of a duty: organizationId={}, dutyId={}";
    public static final String ENDED_DAY_CHECKED =
            "Ended day of a duty handled: organizationId={}, dutyId={}, dayToSettle={}, noticeRequested={}";
    public static final String DAY_TO_SETTLE_SELECTING =
            "Selecting the day to settle as checked for a duty: dutyId={}, today={}";
    public static final String DAY_TO_SETTLE_SELECTED =
            "Day to settle as checked for a duty selected: dutyId={}, day={}";
    public static final String CHECKED_DAY_SETTLING = "Settling the checked day of a duty: dutyId={}, day={}";
    public static final String CHECKED_DAY_SETTLED =
            "Checked day of a duty handled: dutyId={}, day={}, settledByThisCall={}";
    public static final String FIRST_CHECK_NOT_TOLD =
            "First check of a duty asks for no notice: dutyId={}, settledDay={}";
    public static final String MISSED_DAY_CHECKING =
            "Checking whether a duty missed its run on a day: dutyId={}, day={}";
    public static final String MISSED_DAY_CHECKED = "Missed run of a duty checked: dutyId={}, day={}, missed={}";
}
