package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.shrine.agent.event.AgentTicketLockRequestedEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentTicketLockUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private AgentTicketQueryService agentTicketQueryService;

    private AgentTicketLock agentTicketLock;

    @BeforeEach
    void setUp() {
        agentTicketLock = new AgentTicketLock(applicationEventPublisher, agentTicketQueryService);
    }

    /**
     * For a live ticket the lock first publishes the request for the ticket's row lock and only then reads whether
     * Kaya's copy is live, and answers true, so the answer holds under the lock.
     */
    @Test
    void lock_liveTicket_asksForTheRowLockBeforeItReadsTheCopy() {
        when(agentTicketQueryService.isLive(organizationId, ticketId)).thenReturn(true);

        assertThat(agentTicketLock.lock(organizationId, ticketId)).isTrue();

        InOrder order = inOrder(applicationEventPublisher, agentTicketQueryService);
        order.verify(applicationEventPublisher).publishEvent(new AgentTicketLockRequestedEvent(organizationId,
                ticketId));
        order.verify(agentTicketQueryService).isLive(organizationId, ticketId);
    }

    /**
     * A ticket that is gone from Kaya's copy is still locked first and then read, and the lock answers false.
     */
    @Test
    void lock_ticketGoneFromTheCopy_locksAndAnswersFalse() {
        when(agentTicketQueryService.isLive(organizationId, ticketId)).thenReturn(false);

        assertThat(agentTicketLock.lock(organizationId, ticketId)).isFalse();

        InOrder order = inOrder(applicationEventPublisher, agentTicketQueryService);
        order.verify(applicationEventPublisher).publishEvent(new AgentTicketLockRequestedEvent(organizationId,
                ticketId));
        order.verify(agentTicketQueryService).isLive(organizationId, ticketId);
    }

    /**
     * A missing ticket id, as after the ticket was deleted, publishes no lock request, reads nothing and answers
     * false, since there is no row to lock.
     */
    @Test
    void lock_noTicket_asksForNothingAndAnswersFalse() {
        assertThat(agentTicketLock.lock(organizationId, null)).isFalse();

        verifyNoInteractions(applicationEventPublisher, agentTicketQueryService);
    }
}
