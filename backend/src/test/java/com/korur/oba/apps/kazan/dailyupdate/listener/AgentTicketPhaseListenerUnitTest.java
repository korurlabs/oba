package com.korur.oba.apps.kazan.dailyupdate.listener;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.apps.kazan.dailyupdate.validator.DailyUpdateValidator;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentTicketPhaseChangedEvent;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class AgentTicketPhaseListenerUnitTest {

    @Mock
    private DailyUpdateValidator dailyUpdateValidator;
    @Mock
    private DailyUpdateService dailyUpdateService;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentTicketPhaseListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();

    private User agent;
    private AgentTicketPhaseChangedEvent phaseChange;

    @BeforeEach
    void setUp() {
        agent = User.builder().build();
        agent.setId(agentId);
        phaseChange = new AgentTicketPhaseChangedEvent(organizationId, ticketId, agentId, AgentWorkPhase.BUILDING);
    }

    @Nested
    @DisplayName("Showing where an agent's work on a ticket stands on the agent's daily update card")
    class OnAgentTicketPhaseChanged {

        /**
         * An agent that may still write in Kazan gets the phase recorded on its card of today, for the ticket of
         * the event.
         */
        @Test
        @DisplayName("An agent that may still write gets the event's phase recorded for the ticket on its card")
        void agentMayPost_recordsThePhase() {
            // Arrange: the agent passes the checks.
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenReturn(agent);

            // Act: the phase change is delivered.
            listener.onAgentTicketPhaseChanged(phaseChange);

            // Assert: the service records the phase in the agent's name.
            verify(dailyUpdateService).recordAgentTicketPhase(agent, organizationId, ticketId,
                    AgentWorkPhase.BUILDING);
        }

        /**
         * An agent that may no longer write in Kazan, such as one that lost Kazan, writes no card, and the
         * validator's refusal leaves the listener unchanged for Spring's async handler to log at error.
         */
        @Test
        @DisplayName("An agent that may no longer write in Kazan writes no card, and the refusal leaves the listener")
        void agentMayNotPost_throwsTheRefusalAndWritesNothing() {
            // Arrange: the check of the agent refuses it.
            ForbiddenException refusal = new ForbiddenException(ExceptionSecurityError.FORBIDDEN);
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenThrow(refusal);

            // Act: the phase change is delivered.
            ForbiddenException escaped = assertThrows(ForbiddenException.class,
                    () -> listener.onAgentTicketPhaseChanged(phaseChange));

            // Assert
            // The refusal leaves the listener as the validator threw it.
            assertThat(escaped).isSameAs(refusal);
            // Nothing is recorded.
            verifyNoInteractions(dailyUpdateService);
        }

        /**
         * An agent that left the organization since the change has nobody to write in the name of: nothing is
         * written, and the missing agent leaves the listener unchanged for Spring's async handler to log at error.
         */
        @Test
        @DisplayName("An agent that is gone writes no card, and the missing agent leaves the listener")
        void agentGone_throwsNotFoundAndWritesNothing() {
            // Arrange: the agent is no agent of the organization any more.
            NotFoundException agentGone = new NotFoundException(ExceptionDomainAgentError.NOT_AGENT_FOUND);
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenThrow(agentGone);

            // Act: the phase change is delivered.
            NotFoundException escaped = assertThrows(NotFoundException.class,
                    () -> listener.onAgentTicketPhaseChanged(phaseChange));

            // Assert
            // The missing agent leaves the listener as the validator threw it.
            assertThat(escaped).isSameAs(agentGone);
            // Nothing is recorded.
            verifyNoInteractions(dailyUpdateService);
        }
    }
}
