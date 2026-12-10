package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;

/**
 * Published by agent work inside the transaction of a run, plan or pull request change that moves the agent's
 * work on a ticket to another {@link AgentWorkPhase}. Kazan shows each agent's work of the day on one daily
 * update card in the agent's name, so the ticket's line on that card follows the phase, and its percentage is
 * written to the ticket as a person's update writes it.
 *
 * The consumer, {@link com.korur.oba.apps.kazan.dailyupdate.listener.AgentTicketPhaseListener}, records the
 * phase after the publishing transaction commits, so a change that rolls back shows nothing, and a card that
 * cannot be written never refuses the change. A change that also tells people carries the same phase on its
 * {@link AgentTicketNoticeRequestedEvent}, because the two listeners run in any order.
 *
 * @param organizationId organization of the ticket's board
 * @param ticketId       the ticket whose line on the agent's card shows the phase
 * @param agentUserId    the agent whose card it is, the author of the card
 * @param phase          where the agent's work on the ticket stands now
 */
public record AgentTicketPhaseChangedEvent(UUID organizationId,
                                           UUID ticketId,
                                           UUID agentUserId,
                                           AgentWorkPhase phase) {
}
