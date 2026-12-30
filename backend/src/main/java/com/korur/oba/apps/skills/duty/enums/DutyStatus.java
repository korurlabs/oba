package com.korur.oba.apps.skills.duty.enums;

/**
 * Purpose:
 * States whether a duty starts runs. Mapped by name to skills_duty_status_enum in PostgreSQL, in its order.
 *
 * Bigger picture:
 * A new duty is STOPPED, so an agent works on a schedule only after a person started the duty.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public enum DutyStatus {

    // Starts a run every time the duty is due.
    ACTIVE,

    // Halted by Skills, not by a person.
    PAUSED,

    // Not started yet, or stopped by a person. Only a person starts it.
    STOPPED
}
