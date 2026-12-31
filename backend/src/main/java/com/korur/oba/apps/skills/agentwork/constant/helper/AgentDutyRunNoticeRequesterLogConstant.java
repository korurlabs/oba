package com.korur.oba.apps.skills.agentwork.constant.helper;

/**
 * Log messages of the helper that asks for the notices of a failed duty run and of a duty's day without a run. They
 * carry ids, the kind of failure and the day only.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentDutyRunNoticeRequesterLogConstant {

    private AgentDutyRunNoticeRequesterLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String REQUESTING_NOTICE =
            "Asking for the notice of a failed run: runId={}, dutyId={}, failure={}";
    public static final String NOTICE_REQUEST_HANDLED =
            "Request for the notice of a failed run handled: runId={}, dutyId={}, failure={}, noticeRequested={}";
    public static final String NOTICE_REQUESTED =
            "Notice of a failed duty run asked for: runId={}, dutyId={}, failure={}";
    public static final String REQUESTING_NOTICE_OF_DAY_WITHOUT_RUN =
            "Asking for the notice of a day without a run: dutyId={}, day={}";
    public static final String NOTICE_OF_DAY_WITHOUT_RUN_REQUESTED =
            "Notice of a day without a run asked for: dutyId={}, day={}, noticeId={}";
}
