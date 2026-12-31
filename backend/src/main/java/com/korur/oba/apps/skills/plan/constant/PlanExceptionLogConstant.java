package com.korur.oba.apps.skills.plan.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages written just before a decision on a plan, or its withdrawal, is refused.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PlanExceptionLogConstant {

    private PlanExceptionLogConstant() {
    }

    public static final String AGENT_PLAN_ALREADY_DECIDED = "Refused {} by user {} on agent plan {} version {}: the plan is already {}";
    public static final String AGENT_PLAN_OWN_DECISION = "Refused {} by user {} on agent plan {}: the user is the plan's own agent";
    public static final String AGENT_DECISION_FINAL = "Refused withdrawal of {} feedback {} on agent plan {} by user {}: it queued a run";
    public static final String VERSION_NOT_FOUND = "Refused the decision of user {} on version {} of plan {}: no such version";
    public static final String FEEDBACK_COMMENT_MISSING = "{} on plan {} by user {} has no comment";
    public static final String FEEDBACK_LINES_INVALID = "Feedback on plan {} version {} by user {} has lines {} to {}, the version has {}";
    public static final String DECISION_VERSION_NOT_LATEST = "{} on plan {} version {} by user {} refused; the latest version is {}";
    public static final String SESSION_APPROVAL_NOT_OWN_PLAN = "Refused approval by user {} of plan {} from session {}: the plan's user is {} and its latest version came from session row {}";
    public static final String SESSION_APPROVAL_NOT_OPEN = "Refused approval by user {} of plan {} from session {}: the plan is {}";
    public static final String REVIEWER_AGENT_NOT_AGENT_PLAN = "Refused the reviewer agent {} on plan {}: the plan is a {} plan";
    public static final String REVIEWER_AGENT_VERSION_NOT_FOUND = "Refused the reviewer agent {} on version {} of plan {}: no such version";
}
