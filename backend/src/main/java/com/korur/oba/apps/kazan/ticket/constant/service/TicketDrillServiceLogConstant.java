package com.korur.oba.apps.kazan.ticket.constant.service;

/**
 * Purpose:
 * Holds the log messages of the ticket drill service, which completes a drill ticket that reached DONE and
 * opens the next ticket of a recurring drill.
 *
 * Bigger picture:
 * The completion of a drill ticket logs what was asked at its start and what it did at its end, so a missing
 * next drill ticket can be traced to the DONE that should have opened it. Final
 * with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-09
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

    // Logged after the completion, with whether it opened a next drill ticket.
    public static final String DRILL_TICKET_COMPLETED = "Drill ticket completed: ticketId={}, organizationId={}, "
            + "drill={}, nextTicketOpened={}, nextDueDay={}";

    // Logged when a finished drill ticket asks for its next ticket, with the due date of that one.
    public static final String NEXT_DRILL_TICKET_OPENING = "Opening the next drill ticket: organizationId={}, "
            + "previousTicketId={}, dueDate={}";

    // Logged after the next drill ticket is stored, with what it took over and who was left out.
    public static final String NEXT_DRILL_TICKET_OPENED = "Next drill ticket {} opened on board {} after ticket {}: "
            + "assignees={}, reviewers={}, risks={}, controls={}, usersLeftOutWithoutKazanAccess={}";
}
