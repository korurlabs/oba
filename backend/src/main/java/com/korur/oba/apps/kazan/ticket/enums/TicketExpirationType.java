package com.korur.oba.apps.kazan.ticket.enums;

/**
 * Names what an EXPIRATION ticket reminds about, so the renewal work behind it can be told apart: a technical
 * renewal, a rotation, a commercial renewal with a supplier or a hardware replacement.
 *
 * Stored on an EXPIRATION ticket as the Postgres enum kazan_ticket_expiration_type_enum, whose values must stay
 * equal to these. A plain list of values: every type takes the same expiration fields.
 */
public enum TicketExpirationType {

    // A TLS, code signing, Apple push or client certificate; the most common cause of an outage, renewed by a
    // technical step.
    CERTIFICATE,

    // A domain registration; a lapse takes down mail and web, renewed at the registrar.
    DOMAIN,

    // An API key, client secret, token, service password or SSH key; renewed by rotating it.
    CREDENTIAL,

    // A SaaS or cloud plan billed per term; a commercial renewal with a supplier.
    SUBSCRIPTION,

    // A software licence or a support or maintenance term; its end takes away support or use rights.
    LICENSE,

    // A supplier agreement, SLA, insurance or certification held; usually bound to a notice period.
    CONTRACT,

    // A hardware warranty or the end of vendor support; leads to a replacement, not a renewal.
    WARRANTY,

    // Anything else with an end date, so no type is forced on an odd case.
    OTHER
}
