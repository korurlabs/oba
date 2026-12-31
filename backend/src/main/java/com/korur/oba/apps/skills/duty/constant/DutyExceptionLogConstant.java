package com.korur.oba.apps.skills.duty.constant;

/**
 * Purpose:
 * Holds the log messages written just before a request about a duty is refused.
 *
 * Bigger picture:
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-28
 */
public final class DutyExceptionLogConstant {

    private DutyExceptionLogConstant() {
    }

    public static final String DUTY_NOT_FOUND = "Duty {} not found";
    public static final String DUTY_VERSION_OUTDATED = "Duty {} has version {}, but the change is based on version {}";
    public static final String DUTY_AGENT_NOT_ACTIVE = "User {} is no active agent of the organization";
    public static final String DUTY_NAMED_USER_NOT_ACTIVE_PERSON = "User {} is no active person of the organization";
}
