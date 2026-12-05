package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.service.AgentTicketReader;

/**
 * Takes the row lock of an agent's ticket before a change to the ticket's runs, plans or pull requests, and
 * tells whether the ticket is still live.
 *
 * A person's change of a ticket locks the ticket row first and then, inside the same transaction, cancels
 * the ticket's runs. A run change that locked a run, a plan or a pull request first and then asked the ticket
 * app to comment on or move the ticket would wait for the ticket row while the ticket change waits for the
 * run: a deadlock. So every run change takes the ticket row first, through
 * {@link AgentTicketReader#lockLive}, which the ticket app answers inside the caller's transaction, so the
 * lock holds until that transaction ends and nobody can delete the ticket meanwhile.
 *
 * Used by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunServiceImpl} and
 * {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunSweepServiceImpl}.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketLock {

    private final AgentTicketReader agentTicketReader;

    /**
     * Locks the ticket's row in the ticket app. Must run inside the caller's read-write transaction.
     *
     * @param organizationId organization of the ticket
     * @param ticketId       the ticket, nullable once its row was removed
     * @return true when the ticket exists in the organization and is not deleted; false otherwise, and then
     *         nothing is locked
     */
    public boolean lock(UUID organizationId, UUID ticketId) {
        return ticketId != null && agentTicketReader.lockLive(organizationId, ticketId);
    }
}
