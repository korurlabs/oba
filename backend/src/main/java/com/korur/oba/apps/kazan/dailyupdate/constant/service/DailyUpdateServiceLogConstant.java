package com.korur.oba.apps.kazan.dailyupdate.constant.service;

/**
 * Log message constants for daily update service operations.
 */
public final class DailyUpdateServiceLogConstant {

    private DailyUpdateServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DAILY_UPDATE_CREATED = "Daily update created: {}. Lines: {}, progress synced: {}";
    public static final String DAILY_UPDATE_EDITED = "Daily update edited: {}. Lines: {}, progress synced: {}";
    public static final String DAILY_UPDATE_DELETED = "Daily update deleted: {}";
    public static final String DAILY_UPDATE_TICKET_PROGRESS_SYNCED = "Daily update {} set progress of ticket {} to {}";
    public static final String DAILY_UPDATE_NUDGE_CREATED = "Daily update nudge sent: {}. Organization: {}, recipient: {}, day: {}";
    public static final String AGENT_NOTICE_POSTING = "Agent notice posting: agent {}, ticket {}, recipients {}";
    public static final String AGENT_NOTICE_POSTED = "Agent notice posted: agent {}, ticket {}, reply {}, mentioned {}";
    public static final String AGENT_CARD_PHASE_RECORDING = "Agent card phase recording: agent {}, ticket {}, phase {}";
    public static final String AGENT_CARD_PHASE_RECORDED = "Agent card phase recorded: agent {}, ticket {}, phase {}, card {}";
    public static final String AGENT_REMINDER_POSTING = "Agent reminder posting: agent {}, tickets {}";
    public static final String AGENT_REMINDER_POSTED = "Agent reminder posted: agent {}, tickets {}, reply {}, mentioned {}";
    public static final String AGENT_INPUT_TAKING = "Agent input taking: reply {}";
    public static final String AGENT_INPUT_SKIPPED_NOT_IN_AN_AGENT_THREAD = "Agent input skipped, the reply is not in an agent's thread in the Updates channel, or was edited or deleted since: reply {}";
    public static final String AGENT_INPUT_SKIPPED_AUTHOR_IS_AN_AGENT = "Agent input skipped, an agent wrote the reply: reply {}";
    public static final String AGENT_INPUT_SKIPPED_AGENT_NOT_MENTIONED = "Agent input skipped, the reply does not mention the thread's agent: reply {}, agent {}";
    public static final String AGENT_INPUT_KEPT = "Agent input kept: reply {}, agent {}, ticket {}";
    public static final String AGENT_INPUT_ANSWERED = "Agent input answered: reply {}, agent {}, tickets found {}, answer {}";
}
