package com.korur.oba.apps.kazan.ticket.constant.helper;

/**
 * Purpose:
 * Log messages of the ticket reads Kazan answers for agent work. Arguments are ticket ids and yes or no
 * answers only, never a ticket's key, title or creator.
 *
 * Bigger picture:
 * They tell why a ticket was not taken for an agent: it was not found, or its origin was read.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
public final class KazanAgentTicketReaderLogConstant {

    private KazanAgentTicketReaderLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String ORIGIN_FINDING = "Finding the origin of ticket {}";
    public static final String ORIGIN_FOUND = "Found the origin of ticket {}: found={}";

    public static final String LIVE_TICKET_FINDING = "Finding live ticket {}";
    public static final String LIVE_TICKET_FOUND = "Found live ticket {}: found={}";

    public static final String ORIGIN_BUILDING = "Building the origin of ticket {}";
    public static final String ORIGIN_BUILT = "Built the origin of ticket {}: built={}";
}
