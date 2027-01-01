package com.korur.oba.apps.kaya.dutyaction.constant.service;

/**
 * Purpose:
 * Holds the log messages of the services that store and read verdicts on proposed actions. They carry ids, and for a
 * read whether there is a verdict, but never a part of a verdict or a proposal.
 *
 * Bigger picture:
 * The reason of a verdict is untrusted text of an agent and may repeat what a customer wrote, so it must never reach a
 * log line. Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
public final class DutyActionVerdictServiceLogConstant {

    private DutyActionVerdictServiceLogConstant() {
    }

    public static final String VERDICT_GIVING = "Giving a verdict on proposed action {}";
    public static final String VERDICT_STORED = "Stored verdict {} on proposed action {} from reviewer agent {}";
    public static final String VERDICT_GIVEN = "Gave a verdict on proposed action {}";
    public static final String VERDICT_FINDING = "Finding the verdict on proposed action {}";
    public static final String VERDICT_LOOKED_UP = "Looked up the verdict on proposed action {}, found: {}";
}
