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
 * @updated 2026-12-22
 */
public final class TicketExpirationServiceLogConstant {

    private TicketExpirationServiceLogConstant() {
    }

    // Logged when a ticket is checked for a reminder due now.
    public static final String TICKET_REMINDING = "Reminding expiration ticket: ticketId={}, now={}";

    // Logged when the ticket is done, deleted, no longer an expiration or has no step due now.
    public static final String TICKET_NOT_DUE = "No reminder due for ticket {}";

    // Logged when the people to remind of a ticket with a due step are looked up.
    public static final String RESOLVING_RECIPIENTS = "Resolving the people to remind of ticket {}";

    // Logged when nobody on the ticket can act, so the organization's OWNERs and ADMINs are reminded instead.
    public static final String FALLING_BACK_TO_ADMINS = "Nobody on ticket {} can act, reminding the organization's "
            + "OWNERs and ADMINs instead: admins={}";

    // Logged when the people to remind of a ticket are known.
    public static final String RECIPIENTS_RESOLVED = "Resolved the people to remind of ticket {}: recipients={}";

    // Logged when the due step is about to be recorded for each person to remind.
    public static final String RECORDING_REMINDERS = "Recording reminders of ticket {} at step {}: recipients={}";

    // Logged when the due step was recorded for each person and an email queued for each new record.
    public static final String REMINDERS_RECORDED = "Recorded reminders of ticket {} at step {}: emailsQueued={}";

    // Logged after the reminders of the due step were recorded: at info when an email was queued, else at debug.
    public static final String TICKET_REMINDED = "Reminded expiration ticket {} at step {}: recipients={}, "
            + "emailsQueued={}";

    public static final String DUE_TICKETS_FINDING = "Finding expiration tickets due for a reminder at {}";
    public static final String DUE_TICKETS_FOUND = "Found {} expiration tickets due for a reminder at {}";
    public static final String EXPIRATION_TICKET_COMPLETING = "Completing expiration ticket {} of organization {}, "
            + "moved by {}";
    public static final String EXPIRATION_TICKET_COMPLETED = "Completed expiration ticket {}: nextTicketOpened={}, "
            + "nextExpiresAt={}";
    public static final String NEXT_EXPIRATION_TICKET_OPENING = "Opening the expiration ticket after ticket {}, "
            + "expiring at {}";
    public static final String NEXT_EXPIRATION_TICKET_OPENED = "Opened next expiration ticket {} on board {} after "
            + "ticket {}: people={}, peopleWithAccess={}";
}
