package com.korur.oba.apps.kaya.duty.constant;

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
 * @updated 2026-12-27
 */
public final class DutyExceptionLogConstant {

    private DutyExceptionLogConstant() {
    }

    public static final String DUTY_NOT_FOUND = "Duty {} not found";
}
