package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.service.AgentTicketReader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentTicketLockUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();

    @Mock
    private AgentTicketReader agentTicketReader;

    private AgentTicketLock agentTicketLock;

    @BeforeEach
    void setUp() {
        agentTicketLock = new AgentTicketLock(agentTicketReader);
    }

    /**
     * A live ticket is locked by the ticket app, and the lock passes on its answer.
     */
    @Test
    void lock_liveTicket_answersTrue() {
        when(agentTicketReader.lockLive(organizationId, ticketId)).thenReturn(true);

        assertThat(agentTicketLock.lock(organizationId, ticketId)).isTrue();
    }

    /**
     * A ticket that is deleted or of another organization is not live, and the lock answers false.
     */
    @Test
    void lock_ticketNotLive_answersFalse() {
        when(agentTicketReader.lockLive(organizationId, ticketId)).thenReturn(false);

        assertThat(agentTicketLock.lock(organizationId, ticketId)).isFalse();
    }

    /**
     * A missing ticket id, as after the ticket's row was removed, asks the ticket app nothing and answers false,
     * since there is no row to lock.
     */
    @Test
    void lock_noTicket_asksForNothingAndAnswersFalse() {
        assertThat(agentTicketLock.lock(organizationId, null)).isFalse();

        verifyNoInteractions(agentTicketReader);
    }
}
