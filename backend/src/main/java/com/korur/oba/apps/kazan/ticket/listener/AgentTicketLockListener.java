package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.shrine.agent.event.AgentTicketLockRequestedEvent;

/**
 * Takes a ticket's row lock for agent work before it changes the ticket's runs, plans or pull requests.
 *
 * A ticket change locks the ticket row first and then, through its synchronous events, updates agent work's
 * copy of the ticket and ends its runs. Agent work takes the same row first for the same reason, so the two
 * never lock in opposite orders. The handler runs synchronously inside the caller's transaction, so the lock
 * holds until that transaction ends. Whether the ticket is live is read by agent work from its copy, which
 * this app keeps current under the same lock.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketLockListener {

    private final TicketQueryService ticketQueryService;

    /**
     * Locks the live ticket row; a deleted or unknown ticket has no row to lock.
     *
     * @param event the ticket agent work is about to change runs of
     */
    @EventListener
    public void onAgentTicketLockRequested(AgentTicketLockRequestedEvent event) {
        ticketQueryService.lockForUpdate(event.ticketId());
    }
}
