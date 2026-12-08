package com.korur.oba.apps.kazan.ticket.enums;

/**
 * Names the kind of exercise a DRILL ticket is, so the drill register can group drills by what they rehearse.
 *
 * Stored on a DRILL ticket as the Postgres enum kazan_ticket_drill_type_enum, whose values must stay equal to
 * these. The type informs the reader; the playbook decides what the agent actually does.
 */
public enum TicketDrillType {

    // Deliberately breaks a part of the platform to see that it recovers.
    CHAOS_ENGINEERING,

    // Restores a backup and checks that the restored data is usable.
    BACKUP_RESTORE,

    // Fails over a whole service or site to the recovery setup.
    DISASTER_RECOVERY,

    // Rehearses the response to a security incident.
    SECURITY_INCIDENT
}
