package com.korur.oba.apps.skills.agentwork.constant.helper;

/**
 * Log messages of the reports agent runs write on their tickets.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunTicketReporterLogConstant {

    private AgentRunTicketReporterLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String COMMENT_SKIPPED_TICKET_GONE =
            "Agent comment not written, the ticket is gone: ticketId={}, agentUserId={}";
    public static final String COMMENT_SKIPPED_AGENT_GONE =
            "Agent comment not written, the agent is gone from the organization: ticketId={}, agentUserId={}";
    public static final String REPORTING_PHASE =
            "Reporting where the agent's work on a ticket stands: ticketId={}, agentUserId={}, phase={}";
    public static final String PHASE_REPORTED =
            "Phase of the agent's work on a ticket reported: ticketId={}, agentUserId={}, phase={}, published={}";
    public static final String REQUESTING_REMINDER =
            "Asking for the morning reminder of an agent's waiting tickets: agentUserId={}, waitingTickets={}";
    public static final String REMINDER_REQUESTED =
            "Morning reminder of an agent's waiting tickets asked for: agentUserId={}, items={}, deciders={}, owner={}";
    public static final String NOTIFYING_OWNER =
            "Telling the agent's owner about a ticket: ticketId={}, agentUserId={}";
    public static final String OWNER_NOTIFIED =
            "Agent's owner told about a ticket: ticketId={}, agentUserId={}, recipients={}";
    public static final String NOTIFYING_DECIDERS =
            "Telling the deciders of the agent's plan about a ticket: ticketId={}, agentUserId={}";
    public static final String DECIDERS_NOTIFIED =
            "Deciders of the agent's plan told about a ticket: ticketId={}, agentUserId={}, recipients={}";
    public static final String NOTIFYING_ASSIGNER =
            "Telling the person who assigned the agent about a ticket: ticketId={}, agentUserId={}";
    public static final String ASSIGNER_NOTIFIED =
            "Person who assigned the agent told about a ticket: ticketId={}, agentUserId={}, assignerUserId={}";
    public static final String REPORTING_RUN_END =
            "Reporting the end of an agent's run on its ticket: ticketId={}, agentUserId={}";
    public static final String RUN_END_REPORTED =
            "End of an agent's run reported: ticketId={}, agentUserId={}, agentSignedTheComment={}";
}
