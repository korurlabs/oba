package com.korur.oba.apps.kazan.ticket.constant.helper;

/**
 * Purpose:
 * Log messages of the ticket mention provider. Arguments are counts, yes or no answers and the
 * mentioned ticket's id only, never search text, ticket keys or titles, so a log never exposes what
 * a user typed or what a ticket is called.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class TicketMentionProviderLogConstant {

    private TicketMentionProviderLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TARGETS_SEARCHING =
            "Searching ticket mention targets: amount={}";
    public static final String TARGETS_SEARCHED =
            "Searched ticket mention targets: found={}";

    public static final String TARGETS_RESOLVING =
            "Resolving readable ticket mention targets: requested={}";
    public static final String TARGETS_RESOLVED =
            "Resolved readable ticket mention targets: requested={}, resolved={}";

    public static final String READERS_FILTERING =
            "Filtering readers of ticket {}: candidates={}";
    public static final String READERS_FILTERED =
            "Filtered readers of ticket {}: candidates={}, readers={}";

    public static final String MENTIONER_CHECKING =
            "Checking whether the user may mention tickets: wanted={}";
    public static final String MENTIONER_CHECKED =
            "Checked whether the user may mention tickets: allowed={}";
    public static final String MENTIONER_NOT_CHECKED =
            "Ticket mentioner not checked because nothing was requested: wanted={}";

    public static final String SEARCHED_TICKETS_FINDING =
            "Finding searched tickets: mentioner={}, amount={}";
    public static final String SEARCHED_TICKETS_FOUND =
            "Found searched tickets: found={}";

    public static final String READABLE_TICKETS_FINDING =
            "Finding readable tickets: mentioner={}, requested={}";
    public static final String READABLE_TICKETS_FOUND =
            "Found readable tickets: found={}";

    public static final String MENTIONED_TICKET_FINDING =
            "Finding mentioned ticket {}: candidates={}";
    public static final String MENTIONED_TICKET_FOUND =
            "Found mentioned ticket {}: found={}";

    public static final String TICKET_TARGETS_BUILDING =
            "Building mention targets from tickets: tickets={}";
    public static final String TICKET_TARGETS_BUILT =
            "Built mention targets from tickets: targets={}";

    public static final String REQUESTED_TARGETS_SELECTING =
            "Selecting requested ticket mention targets: targets={}, requested={}";
    public static final String REQUESTED_TARGETS_SELECTED =
            "Selected requested ticket mention targets: selected={}";

    public static final String BOARD_MEMBER_CANDIDATES_SELECTING =
            "Selecting candidates who are members of the ticket's board: tickets={}, candidates={}";
    public static final String BOARD_MEMBER_CANDIDATES_SELECTED =
            "Selected candidates who are members of the ticket's board: selected={}";

    public static final String TICKET_READERS_SELECTING =
            "Selecting board member candidates with Kazan access: candidates={}";
    public static final String TICKET_READERS_SELECTED =
            "Selected board member candidates with Kazan access: readers={}";
}
