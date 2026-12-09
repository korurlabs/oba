package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.dto.AgentWaitingItem;

/**
 * Published once each workday morning per agent with tickets that wait for people, so the people who must act
 * hear about them again: a ticket comment and the first notice are easy to miss. Kazan posts one reminder reply
 * under the agent's daily update card that lists every item and mentions its people, and shows each item's phase
 * on the card.
 *
 * The scheduler that publishes it runs outside a transaction, so the consumer,
 * {@link com.korur.oba.apps.kazan.dailyupdate.listener.AgentReminderListener}, listens synchronously; a listener
 * that waited for a commit would never run.
 *
 * @param organizationId organization of the agent and its tickets
 * @param agentUserId    the agent whose card gets the reminder, the reminder's author
 * @param items          the agent's waiting tickets, one block of the reminder each, in this order
 */
public record AgentReminderRequestedEvent(UUID organizationId,
                                          UUID agentUserId,
                                          List<AgentWaitingItem> items) {

    public AgentReminderRequestedEvent {
        items = List.copyOf(items);
    }
}
