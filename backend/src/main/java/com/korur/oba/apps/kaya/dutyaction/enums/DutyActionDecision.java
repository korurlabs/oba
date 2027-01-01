package com.korur.oba.apps.kaya.dutyaction.enums;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonCreator;

/**
 * Purpose:
 * Lists what a reviewer agent can decide about a proposed marketing action. Mapped by name to
 * kaya_duty_action_decision_enum in PostgreSQL, in its order.
 *
 * Bigger picture:
 * A proposed action without a decision is neither of these. That it was not judged in time is worked out from its
 * age and never stored as a decision. In JSON a decision is read by its exact name only, see {@link #fromName}.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
public enum DutyActionDecision {

    // The action may be run exactly as it was proposed.
    APPROVED,

    // The action must not be run.
    REFUSED;

    /**
     * Purpose:
     * Reads a decision from JSON by its exact name, in capitals.
     *
     * Bigger picture:
     * Without this reader Jackson also takes a number as the position in the list, so 0 would approve an action that
     * nobody approved by name. A JSON null does not reach this method and stays null, so a missing decision can be
     * told apart from a wrong one.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @param name the decision as it was sent
     * @return the decision with exactly this name
     * @throws IllegalArgumentException when no decision has this name
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static DutyActionDecision fromName(String name) {
        // Only the exact name counts; a number, another case or an unknown name is refused.
        return valueOf(name);
    }
}
