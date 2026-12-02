package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.shrine.agent.event.AgentTicketLockRequestedEvent;

/**
 * Takes the row lock of an agent's ticket before a change to the ticket's runs, plans or pull requests, and
 * tells whether the ticket is still live.
 *
 * A person's change of a ticket locks the ticket row first and then, inside the same transaction, updates
 * Kaya's copy of the ticket and cancels its runs. A run change that locked a run, a plan, a pull request or
 * the copy first and then asked the ticket app to comment on or move the ticket would wait for the ticket row
 * while the ticket change waits for the run: a deadlock. So every run change takes the ticket row first. The
 * ticket app takes it on an {@link AgentTicketLockRequestedEvent}, synchronously inside the caller's
 * transaction, so the lock holds until the caller's transaction ends.
 *
 * Liveness is read from Kaya's copy after the lock: the ticket app changes the copy only under the same row
 * lock, so the answer holds until the caller's transaction ends.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketLock {

    private final ApplicationEventPublisher applicationEventPublisher;
    private final AgentTicketQueryService agentTicketQueryService;

    /**
     * Locks the ticket's row in the ticket app, then reads its copy. Must run inside the caller's read-write
     * transaction.
     *
     * @param organizationId organization of the ticket
     * @param ticketId       the ticket, nullable once it was deleted
     * @return true when the ticket's copy exists in the organization and is not deleted; false otherwise,
     *         and without a lock when there is no ticket
     */
    public boolean lock(UUID organizationId, UUID ticketId) {
        if (ticketId == null) {
            return false;
        }
        applicationEventPublisher.publishEvent(new AgentTicketLockRequestedEvent(organizationId, ticketId));
        return agentTicketQueryService.isLive(organizationId, ticketId);
    }
}
