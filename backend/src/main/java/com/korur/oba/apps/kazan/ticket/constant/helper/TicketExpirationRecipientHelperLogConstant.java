package com.korur.oba.apps.kazan.ticket.constant.helper;

/**
 * Purpose:
 * Holds the log messages of the ticket expiration recipient helper, which decides who is reminded of an expiration
 * ticket.
 *
 * Bigger picture:
 * Arguments are ticket ids and counts only, never an email address, so a reminder an admin received can be traced
 * back to the ticket it came from. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class TicketExpirationRecipientHelperLogConstant {

    private TicketExpirationRecipientHelperLogConstant() {
    }

    // Logged when the people to remind of a ticket with a due step are looked up.
    public static final String RESOLVING_RECIPIENTS = "Resolving the people to remind of ticket {}";

    // Logged when nobody on the ticket can act, so the organization's OWNERs and ADMINs are reminded instead.
    public static final String FALLING_BACK_TO_ADMINS = "Nobody on ticket {} can act, reminding the organization's "
            + "OWNERs and ADMINs instead: admins={}";

    // Logged when the people to remind of a ticket are known.
    public static final String RECIPIENTS_RESOLVED = "Resolved the people to remind of ticket {}: recipients={}";
}
