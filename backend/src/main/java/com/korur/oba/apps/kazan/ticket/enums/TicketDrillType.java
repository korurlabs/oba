package com.korur.oba.apps.kazan.ticket.enums;

/**
 * Names the kind of test a DRILL ticket is, after NIST SP 800-84: a test exercises a procedure or a system, an
 * exercise exercises people and a response. The type decides what the drill links to: a procedure test names the
 * runbook it carries out, a response exercise names the playbook it works, a chaos experiment states its
 * experiment in five fields, names no runbook and may name a playbook as the response under test. The subject of
 * the drill (backup, disaster recovery, security) comes from the runbook or playbook and from the ticket's
 * control, never from the type.
 *
 * Stored on a DRILL ticket as the Postgres enum kazan_ticket_drill_type_enum, whose values must stay equal to
 * these. A plain list of values: which fields each type requires and forbids is checked by the drill validator.
 */
public enum TicketDrillType {

    // Can we carry out this task correctly? Such as a backup restore, a certificate rotation or the failover of
    // one database, done by following one runbook step by step.
    PROCEDURE_TEST,

    // Do we handle this situation end to end? Such as ransomware, phishing or a full-site disaster recovery,
    // rehearsed by working one playbook, whose agent decides which of its runbooks apply.
    RESPONSE_EXERCISE,

    // Does the system hold when this breaks? Such as stopping a node, killing pods or adding latency: one fault
    // picked within the declared scope, with the steady state measured before, during and after.
    CHAOS_EXPERIMENT
}
