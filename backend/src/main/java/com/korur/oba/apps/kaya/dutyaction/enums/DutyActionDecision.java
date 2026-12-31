package com.korur.oba.apps.kaya.dutyaction.enums;

/**
 * Purpose:
 * Lists what a reviewer agent can decide about a proposed marketing action. Mapped by name to
 * kaya_duty_action_decision_enum in PostgreSQL, in its order.
 *
 * Bigger picture:
 * A proposed action without a decision is neither of these. That it was not judged in time is worked out from its
 * age and never stored as a decision.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public enum DutyActionDecision {

    // The action may be run exactly as it was proposed.
    APPROVED,

    // The action must not be run.
    REFUSED
}
