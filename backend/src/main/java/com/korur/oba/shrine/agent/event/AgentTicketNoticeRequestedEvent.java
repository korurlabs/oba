package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal

/**
 * Published when a person must act on an agent's ticket: a plan that waits for a decision, a run that ended
 * or a build that waits, a pull request that used its pushes or closed without a merge, a comment the agent
 * wrote, or an assignment that started no plan run. A ticket comment alone reaches nobody, so the agent also
 * sends each recipient a direct message in its own name.
 *
 * The consumer, {@link com.korur.oba.apps.kazan.ticket.listener.AgentTicketNoticeListener}, sends the
 * messages after the publishing transaction commits, so a change that rolls back sends nothing, and a
 * message that cannot be sent never refuses the change.
 *
 * @param organizationId   organization of the ticket's board
 * @param ticketId         the ticket the notice is about; its key leads the message
 * @param agentUserId      the agent that sends the message, in its own name
 * @param text             what the person must know or do, with the link to act on
 * @param recipientUserIds the people who must act; each gets their own direct message
 */
public record AgentTicketNoticeRequestedEvent(UUID organizationId,
                                              UUID ticketId,
                                              UUID agentUserId,
                                              String text,
                                              Set<UUID> recipientUserIds) {

    public AgentTicketNoticeRequestedEvent {
        recipientUserIds = Set.copyOf(recipientUserIds);
    }
}
