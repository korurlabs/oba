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
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.apps.kazan.dailyupdate.validator.DailyUpdateValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class AgentTicketNoticeListenerUnitTest {

    private static final String TICKET_KEY = "KZN-7";
    private static final String NOTICE_TEXT = "Plan v2 is waiting for approval";
    private static final String LABEL = "Reviewer";

    @Mock
    private DailyUpdateValidator dailyUpdateValidator;
    @Mock
    private TicketQueryService ticketQueryService;
    @Mock
    private DailyUpdateService dailyUpdateService;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentTicketNoticeListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID deciderId = UUID.randomUUID();

    private User agent;
    private AgentTicketNoticeRequestedEvent notice;

    @BeforeEach
    void setUp() {
        agent = User.builder().build();
        agent.setId(agentId);
        notice = new AgentTicketNoticeRequestedEvent(organizationId, ticketId, agentId, AgentWorkPhase.PLAN_WAITING,
                NOTICE_TEXT, LABEL, Set.of(deciderId));
    }

    @Nested
    @DisplayName("Posting an agent's notice about its ticket for the people who must act")
    class OnAgentTicketNoticeRequested {

        /**
         * An agent that may still write in Kazan, about a ticket that still exists, posts the notice through the
         * daily update service, with the ticket, the phase of the event for the agent's card, the text, the label
         * and the recipients of the event.
         */
        @Test
        @DisplayName("An agent that may still write posts the notice with the ticket, phase, text, label and recipients")
        void agentMayPost_postsTheNoticeWithTheTicketAndPhase() {
            // Arrange
            // The agent passes the checks, and the ticket still exists.
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenReturn(agent);
            Ticket ticket = Ticket.builder().key(TICKET_KEY).title("Fix").build();
            ticket.setId(ticketId);
            when(ticketQueryService.getEntityById(ticketId)).thenReturn(ticket);

            // Act: the notice is delivered.
            listener.onAgentTicketNoticeRequested(notice);

            // Assert: the service posts it in the agent's name, about the ticket, with the event's phase.
            verify(dailyUpdateService).postAgentNotice(agent, organizationId, ticket, AgentWorkPhase.PLAN_WAITING,
                    NOTICE_TEXT, LABEL, Set.of(deciderId));
        }

        /**
         * An agent that may no longer write in Kazan, such as one that lost Kazan, posts nothing, and the
         * validator's refusal leaves the listener unchanged for Spring's async handler to log at error.
         */
        @Test
        @DisplayName("An agent that may no longer write in Kazan posts nothing, and the refusal leaves the listener")
        void agentMayNotPost_throwsTheRefusalAndPostsNothing() {
            // Arrange: the check of the agent refuses it.
            ForbiddenException refusal = new ForbiddenException(ExceptionSecurityError.FORBIDDEN);
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenThrow(refusal);

            // Act: the notice is delivered.
            ForbiddenException escaped = assertThrows(ForbiddenException.class,
                    () -> listener.onAgentTicketNoticeRequested(notice));

            // Assert
            // The refusal leaves the listener as the validator threw it.
            assertThat(escaped).isSameAs(refusal);
            // The ticket is not read and nothing is posted.
            verifyNoInteractions(ticketQueryService, dailyUpdateService);
        }

        /**
         * A ticket deleted since the notice was asked for has nothing to post about: nothing is posted, and the
         * missing ticket leaves the listener unchanged for Spring's async handler to log at error.
         */
        @Test
        @DisplayName("A ticket deleted since posts nothing, and the missing ticket leaves the listener")
        void ticketGone_throwsNotFoundAndPostsNothing() {
            // Arrange: the agent passes the checks, but the ticket is gone.
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenReturn(agent);
            NotFoundException ticketGone = new NotFoundException(ExceptionDomainKazanError.NOT_TICKET_FOUND);
            when(ticketQueryService.getEntityById(ticketId)).thenThrow(ticketGone);

            // Act: the notice is delivered.
            NotFoundException escaped = assertThrows(NotFoundException.class,
                    () -> listener.onAgentTicketNoticeRequested(notice));

            // Assert
            // The missing ticket leaves the listener as the ticket read threw it.
            assertThat(escaped).isSameAs(ticketGone);
            // Nothing is posted.
            verifyNoInteractions(dailyUpdateService);
        }

        /**
         * An agent that left the organization since the notice was asked for has nobody to post in the name of:
         * nothing is posted, and the missing agent leaves the listener unchanged for Spring's async handler to log
         * at error.
         */
        @Test
        @DisplayName("An agent that is gone posts nothing, and the missing agent leaves the listener")
        void agentGone_throwsNotFoundAndPostsNothing() {
            // Arrange: the agent is no agent of the organization any more.
            NotFoundException agentGone = new NotFoundException(ExceptionDomainAgentError.NOT_AGENT_FOUND);
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenThrow(agentGone);

            // Act: the notice is delivered.
            NotFoundException escaped = assertThrows(NotFoundException.class,
                    () -> listener.onAgentTicketNoticeRequested(notice));

            // Assert
            // The missing agent leaves the listener as the validator threw it.
            assertThat(escaped).isSameAs(agentGone);
            // The ticket is not read and nothing is posted.
            verifyNoInteractions(ticketQueryService, dailyUpdateService);
        }
    }
}
