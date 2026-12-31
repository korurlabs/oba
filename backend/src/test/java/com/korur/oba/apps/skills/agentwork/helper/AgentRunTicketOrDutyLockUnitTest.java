package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("Lock what a run works for before the run starts or ends")
class AgentRunTicketOrDutyLockUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private AgentTicketLock agentTicketLock;
    @Mock
    private DutyQueryService dutyQueryService;

    private AgentRunTicketOrDutyLock agentRunTicketOrDutyLock;

    @BeforeEach
    void setUp() {
        agentRunTicketOrDutyLock = new AgentRunTicketOrDutyLock(agentTicketLock, dutyQueryService);
    }

    @Nested
    @DisplayName("Locking what a run works for")
    class LockBeforeTheRun {

        @Test
        @DisplayName("A duty run locks its duty and no ticket")
        void dutyRun_locksTheDuty() {
            // Arrange: a run that works for a duty.
            UUID dutyId = UUID.randomUUID();
            AgentRun run = AgentRun.builder()
                    .organizationId(organizationId)
                    .kind(AgentRunKind.DUTY)
                    .dutyId(dutyId)
                    .build();

            // Act: lock what the run works for.
            agentRunTicketOrDutyLock.lockBeforeTheRun(run);

            // Assert: the duty is locked and no ticket is asked for.
            verify(dutyQueryService).lockDuty(organizationId, dutyId);
            verifyNoInteractions(agentTicketLock);
        }

        @Test
        @DisplayName("A run on a ticket locks its ticket and no duty")
        void ticketRun_locksTheTicket() {
            // Arrange: a run that builds a ticket.
            UUID ticketId = UUID.randomUUID();
            AgentRun run = AgentRun.builder()
                    .organizationId(organizationId)
                    .kind(AgentRunKind.BUILD)
                    .ticketId(ticketId)
                    .build();

            // Act: lock what the run works for.
            agentRunTicketOrDutyLock.lockBeforeTheRun(run);

            // Assert: the ticket is locked and no duty is asked for.
            verify(agentTicketLock).lock(organizationId, ticketId);
            verifyNoInteractions(dutyQueryService);
        }
    }
}
