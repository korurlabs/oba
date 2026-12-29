package com.korur.oba.apps.kaya.agentwork.constant.helper;

/**
 * Log messages of the helper that asks for the notice of a failed duty run. They carry ids and the kind of
 * failure only.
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
}
