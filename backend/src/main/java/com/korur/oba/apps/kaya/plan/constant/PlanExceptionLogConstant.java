package com.korur.oba.apps.kaya.plan.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages written just before a decision on an AGENT plan, or its withdrawal, is refused.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PlanExceptionLogConstant {

    private PlanExceptionLogConstant() {
    }

    public static final String AGENT_PLAN_ALREADY_DECIDED = "Refused {} by user {} on agent plan {} version {}: the plan is already {}";
    public static final String AGENT_PLAN_OWN_DECISION = "Refused {} by user {} on agent plan {}: the user is the plan's own agent";
    public static final String AGENT_DECISION_FINAL = "Refused withdrawal of {} feedback {} on agent plan {} by user {}: it queued a run";
}
