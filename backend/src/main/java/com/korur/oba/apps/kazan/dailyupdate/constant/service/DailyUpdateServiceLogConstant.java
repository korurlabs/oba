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

    /**
     * Log message for when an agent starts to post the notice about a duty run.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String AGENT_DUTY_NOTICE_POSTING = "Agent duty notice posting: agent {}, run {}, recipient {}";

    /**
     * Log message for when the notice about a duty run is posted, with the reply that carries it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String AGENT_DUTY_NOTICE_POSTED = "Agent duty notice posted: agent {}, run {}, reply {}";

    public static final String AGENT_CARD_PHASE_RECORDING = "Agent card phase recording: agent {}, ticket {}, phase {}";
    public static final String AGENT_CARD_PHASE_RECORDED = "Agent card phase recorded: agent {}, ticket {}, phase {}, card {}";
    public static final String AGENT_REMINDER_POSTING = "Agent reminder posting: agent {}, tickets {}";
    public static final String AGENT_REMINDER_POSTED = "Agent reminder posted: agent {}, tickets {}, reply {}, mentioned {}";
    public static final String AGENT_INPUT_TAKING = "Agent input taking: reply {}";
    public static final String AGENT_INPUT_ANSWERED = "Agent input answered: reply {}, agent {}, tickets found {}, answer {}";
    public static final String AGENT_INPUT_FORGETTING = "Agent input forgetting: message {}";
    public static final String AGENT_INPUT_FORGOTTEN = "Agent input forgotten: message {}";
}
