package com.korur.oba.shrine.agent.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;

/**
 * One ticket of an agent that waits for people, as the agent's morning reminder names it: a plan that waits for a
 * decision, a build that waits for another ticket, or a run that ended and waits to be retried or taken over.
 * Agent work in Skills decides what waits and who must act; Kazan writes it as one block of the reminder under the
 * agent's daily update card, so neither app reads the other's tables.
 *
 * @param ticketId         the ticket that waits
 * @param ticketKey        the ticket's key, which leads the block
 * @param phase            why the ticket waits, which its line on the agent's card shows
 * @param text             what the people must do, with the link to act on
 * @param recipientLabel   why the people are named, such as "Owner"; it leads the line that mentions them
 * @param recipientUserIds the people who must act; each is mentioned in the block
 */
public record AgentWaitingItem(UUID ticketId,
                               String ticketKey,
                               AgentWorkPhase phase,
                               String text,
                               String recipientLabel,
                               Set<UUID> recipientUserIds) {

    public AgentWaitingItem {
        recipientUserIds = Set.copyOf(recipientUserIds);
    }
}
