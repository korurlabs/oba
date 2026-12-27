package com.korur.oba.apps.kaya.duty.constant.service;

/**
 * Purpose:
 * Holds the log messages of the duty services. They carry ids only, never the name or the goal of a duty.
 *
 * Bigger picture:
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public final class DutyServiceLogConstant {

    private DutyServiceLogConstant() {
    }

    public static final String DUTY_READING = "Reading duty {}";
    public static final String DUTY_READ = "Read duty {}";
}
