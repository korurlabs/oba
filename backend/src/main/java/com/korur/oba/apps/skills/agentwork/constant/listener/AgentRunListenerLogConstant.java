package com.korur.oba.apps.skills.agentwork.constant.listener;

/**
 * Log messages of the agent run listeners, and of the listener for a day on which a duty had no run.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunListenerLogConstant {

    private AgentRunListenerLogConstant() {
    }

    public static final String FIRE_FAILED =
            "Agent run fire raised an error: organizationId={}, agentUserId={}, runId={}";
    public static final String FIRE_ROUND_FAILED =
            "Agent run fire round raised an error: organizationId={}, agentUserId={}";
    public static final String DECISION_FAILED =
            "Agent plan decision follow-up raised an error: organizationId={}, planId={}";
    public static final String SESSION_TICKET_LINK_FAILED =
            "Agent run ticket link on an updated session raised an error: organizationId={}, sessionId={}";
    public static final String PLAN_REVIEW_FIRING =
            "Asking the reviewer agent for a verdict: organizationId={}, planId={}, versionId={}";
    public static final String PLAN_REVIEW_FIRE_HANDLED =
            "Plan review fire handled: planId={}, versionId={}, reviewerAgentUserId={}, fired={}";
    public static final String PLAN_REVIEW_SKIPPED_NOT_FOR_REVIEWER =
            "No plan review asked: the plan's repository is not on the review list, or the plan is not known to be "
                    + "inside the listed folder. planId={}, versionId={}, repository={}";
    public static final String CHANGE_REVIEW_FIRING =
            "Asking the reviewer agent for a verdict on a config change: organizationId={}, versionId={}";
    public static final String CHANGE_REVIEW_FIRE_HANDLED =
            "Config change review fire handled: versionId={}, reviewerAgentUserId={}, fired={}";
    public static final String CHANGE_REVIEW_SKIPPED_NO_REVIEWER =
            "No config change review asked: no reviewer agent is configured. versionId={}";
    public static final String CHANGE_REVIEW_SKIPPED_OTHER_ORGANIZATION =
            "No config change review asked: the reviewer agent is no agent of the version's organization. "
                    + "organizationId={}, versionId={}, reviewerAgentUserId={}";
    public static final String CHANGE_REVIEW_SKIPPED_REFUSED =
            "No config change review asked: the change waits for a person. versionId={}, reason={}";
    public static final String DUTY_NOTICE_PUBLISHING =
            "Publishing the notice of a failed duty run: runId={}, dutyId={}, failure={}";
    public static final String DUTY_NOTICE_PUBLISHED =
            "Notice of a failed duty run published: runId={}, dutyId={}, failure={}";
    public static final String DUTY_NOTICE_DUTY_GONE =
            "No notice of a failed duty run published, the duty is gone: runId={}, dutyId={}, failure={}";
    public static final String DUTY_NOTICE_FAILED =
            "Notice of a failed duty run raised an error: runId={}, dutyId={}, failure={}";
    public static final String DAY_WITHOUT_RUN_NOTICE_PUBLISHING =
            "Publishing the notice of a day without a run: dutyId={}, day={}, noticeId={}";
    public static final String DAY_WITHOUT_RUN_NOTICE_PUBLISHED =
            "Notice of a day without a run published: dutyId={}, day={}, noticeId={}";
    public static final String DAY_WITHOUT_RUN_NOTICE_DUTY_GONE =
            "No notice of a day without a run published, the duty is gone: dutyId={}, day={}, noticeId={}";
    public static final String DAY_WITHOUT_RUN_NOTICE_SKIPPED_NOT_ACTIVE =
            "No notice of a day without a run published, the duty is not active: dutyId={}, day={}, noticeId={}, "
                    + "status={}";
    public static final String DAY_WITHOUT_RUN_NOTICE_FAILED =
            "Notice of a day without a run raised an error: dutyId={}, day={}, noticeId={}";
}
