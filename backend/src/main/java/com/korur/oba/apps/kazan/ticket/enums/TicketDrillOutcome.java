package com.korur.oba.apps.kazan.ticket.enums;

/**
 * How a drill ended against its success criteria, recorded by whoever judges the drill. It is kept apart from the
 * ticket's status: a drill that failed is still finished work, and its ticket is DONE once the outcome is recorded.
 *
 * Stored on a DRILL ticket as the Postgres enum kazan_ticket_drill_outcome_enum, whose values must stay equal to
 * these. No outcome (null) means the drill has not been judged yet.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public enum TicketDrillOutcome {

    // Every success criterion was met.
    PASSED,

    // Some success criteria were met and others were not.
    PARTIALLY_PASSED,

    // The drill did not show what it had to show.
    FAILED
}
