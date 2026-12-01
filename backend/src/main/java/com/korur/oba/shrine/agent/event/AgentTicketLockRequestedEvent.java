package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published by agent work inside the transaction of a change to a ticket's runs, plans or pull requests,
 * before it locks any of their rows. The ticket app takes the ticket's row lock, the lock a person's change
 * of the ticket takes first, so both lock in the same order and neither waits on the other in reverse.
 *
 * The consumer listens synchronously, so the lock is held until the publishing transaction ends. A ticket
 * that is deleted or never existed is not locked; agent work reads whether the ticket is live from its own
 * copy, which the ticket app changes only under the same lock.
 *
 * @param organizationId organization of the ticket
 * @param ticketId       the ticket to lock
 */
public record AgentTicketLockRequestedEvent(UUID organizationId, UUID ticketId) {
}
