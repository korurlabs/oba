package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;

/**
 * Published when a person must act on an agent's ticket: a plan that waits for a decision, a run that ended
 * or a build that waits, a pull request that used its pushes or closed without a merge, or an assignment that
 * started no plan run. A ticket comment alone reaches nobody, so the agent also posts the notice in the
 * organization's Updates channel, in its own name, mentioning the people who must act.
 *
 * The consumer, {@link com.korur.oba.apps.kazan.dailyupdate.listener.AgentTicketNoticeListener}, posts the
 * notice after the publishing transaction commits, so a change that rolls back posts nothing, and a notice
 * that cannot be posted never refuses the change.
 *
 * The notice goes under the agent's daily update card, whose ticket line shows where the agent's work stands. The
 * notice carries that phase too, because it and the {@link AgentTicketPhaseChangedEvent} of the same change are
 * handled in any order, and a notice handled first must find or create the card with the right line.
 *
 * @param organizationId   organization of the ticket's board
 * @param ticketId         the ticket the notice is about; its key leads the notice's text
 * @param agentUserId      the agent that posts the notice, in its own name
 * @param phase            where the agent's work on the ticket stands after the change that asks for the notice
 * @param text             what the people must know or do, with the link to act on
 * @param recipientLabel   why the people are named, such as "Owner"; it leads the line that mentions them
 * @param recipientUserIds the people who must act; each is mentioned in the notice
 */
public record AgentTicketNoticeRequestedEvent(UUID organizationId,
                                              UUID ticketId,
                                              UUID agentUserId,
                                              AgentWorkPhase phase,
                                              String text,
                                              String recipientLabel,
                                              Set<UUID> recipientUserIds) {

    public AgentTicketNoticeRequestedEvent {
        recipientUserIds = Set.copyOf(recipientUserIds);
    }
}
