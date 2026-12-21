package com.korur.oba.apps.kazan.ticket.constant.service;

/**
 * Purpose:
 * Holds the log messages of the ticket expiration service, which emails the people of an expiration ticket when
 * it reaches a reminder step.
 *
 * Bigger picture:
 * Each reminder run of a ticket logs what was asked and what it did, with ids and counts only, never an email
 * address, so a missed reminder can be traced. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 */
public final class TicketExpirationServiceLogConstant {

    private TicketExpirationServiceLogConstant() {
    }

    // Logged when a ticket is checked for a reminder due now.
    public static final String TICKET_REMINDING = "Reminding expiration ticket: ticketId={}, now={}";

    // Logged when the ticket is done, deleted, no longer an expiration or has no step due now.
    public static final String TICKET_NOT_DUE = "No reminder due for ticket {}";

    // Logged after the reminders of the due step were recorded: at info when an email was queued, else at debug.
    public static final String TICKET_REMINDED = "Reminded expiration ticket {} at step {}: recipients={}, "
            + "emailsQueued={}";
}
