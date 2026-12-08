package com.korur.oba.apps.kazan.ticket.constant.service;

/**
 * Purpose:
 * Holds the log messages of the ticket drill service, which completes a drill ticket that reached DONE.
 *
 * Bigger picture:
 * The completion of a drill ticket logs what was asked at its start and what it recorded at its end, so a
 * missing evidence item or next drill ticket can be traced to the DONE that should have written it. Final
 * with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class TicketDrillServiceLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private TicketDrillServiceLogConstant() {
    }

    // Logged when a ticket that reached DONE is checked for drill completion.
    public static final String DRILL_TICKET_COMPLETING = "Completing drill ticket: ticketId={}, organizationId={}, "
            + "actorId={}";

    // Logged after the completion, with what it recorded.
    public static final String DRILL_TICKET_COMPLETED = "Drill ticket completed: ticketId={}, organizationId={}, "
            + "drill={}, evidenceRecorded={}, nextTicketOpened={}, nextDueDay={}";
}
