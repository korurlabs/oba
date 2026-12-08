package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names the kind of exercise a drill is, so the register can group drills by what they rehearse.
 *
 * Bigger picture:
 * Stored on every drill as the Postgres enum kazan_compliance_drill_type_enum, whose values must stay equal to these.
 * The type informs the reader; the playbook decides what the agent actually does.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public enum ComplianceDrillType {

    // Deliberately breaks a part of the platform to see that it recovers.
    CHAOS_ENGINEERING,

    // Restores a backup and checks that the restored data is usable.
    BACKUP_RESTORE,

    // Fails over a whole service or site to the recovery setup.
    DISASTER_RECOVERY,

    // Rehearses the response to a security incident.
    SECURITY_INCIDENT
}
