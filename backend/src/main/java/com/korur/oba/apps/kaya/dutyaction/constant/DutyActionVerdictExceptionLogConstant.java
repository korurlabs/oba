package com.korur.oba.apps.kaya.dutyaction.constant;

/**
 * Purpose:
 * Holds the log messages written just before a verdict on a proposed action, or the read of one, is refused. They
 * carry ids and the error code only, never the reason of the verdict or a part of it.
 *
 * Bigger picture:
 * A reason may repeat what the proposal or a customer wrote, so a refused one must not reach a log line either. Kept
 * final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
public final class DutyActionVerdictExceptionLogConstant {

    private DutyActionVerdictExceptionLogConstant() {
    }

    public static final String VERDICT_NOT_ALLOWED = "Verdict on proposed action {} is refused with {}";
    public static final String PROPOSAL_NOT_FOUND = "Proposed action {} was not found, refused with {}";
    public static final String REVIEWER_NOT_ALLOWED = "Agent {} may not judge proposed action {}, refused with {}";
}
