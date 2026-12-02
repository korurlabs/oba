package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.shrine.agent.event.AgentTicketLockRequestedEvent;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class AgentTicketLockListenerUnitTest {

    @Mock
    private TicketQueryService ticketQueryService;

    @InjectMocks
    private AgentTicketLockListener listener;

    /**
     * A lock request locks the requested ticket's row and makes no other call, so agent work takes the ticket's row
     * lock first, in the same order a ticket change does.
     */
    @Test
    void onAgentTicketLockRequested_locksTheTicketRow() {
        UUID ticketId = UUID.randomUUID();

        listener.onAgentTicketLockRequested(new AgentTicketLockRequestedEvent(UUID.randomUUID(), ticketId));

        verify(ticketQueryService).lockForUpdate(ticketId);
        verifyNoMoreInteractions(ticketQueryService);
    }
}
