package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.listener.AgentRunListenerLogConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.kaya.session.event.SessionUpdatedEvent;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.apps.kaya.session.service.SessionService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentRunSessionListenerUnitTest {

    private static final String SESSION_ID = "sess-1";
    private static final String REMOTE_SESSION_ID = "session_01AbCdEf";

    @Mock
    private SessionQueryService sessionQueryService;
    @Mock
    private SessionService sessionService;
    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentTicketQueryService agentTicketQueryService;
    @Mock
    private LoggingService loggingService;

    private AgentRunSessionListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID agentUserId = UUID.randomUUID();
    private final SessionUpdatedEvent event =
            new SessionUpdatedEvent(organizationId, SESSION_ID, Instant.parse("2026-12-01T09:00:00Z"));

    @BeforeEach
    void setUp() {
        listener = new AgentRunSessionListener(sessionQueryService, sessionService, agentRunRepository,
                agentTicketQueryService, loggingService);
    }

    private void givenSessionOnTheWeb() {
        SessionRemoteLinkProjection link = mock(SessionRemoteLinkProjection.class);
        when(link.getUserId()).thenReturn(agentUserId);
        when(link.getRemoteSessionId()).thenReturn(REMOTE_SESSION_ID);
        when(sessionQueryService.findRemoteLink(organizationId, SESSION_ID)).thenReturn(Optional.of(link));
    }

    private AgentRun runningRun(UUID ticketId) {
        return AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).agentUserId(agentUserId)
                .ticketId(ticketId).state(AgentRunState.RUNNING).sessionId(REMOTE_SESSION_ID).build();
    }

    /**
     * An update of a session on the web that records a RUNNING run of its agent links that run's ticket key to the
     * session, because the run's session on the web reports no ticket.
     */
    @Test
    void onSessionUpdated_runningRunOfTheSession_linksItsTicket() {
        givenSessionOnTheWeb();
        UUID ticketId = UUID.randomUUID();
        when(agentRunRepository.findAllByOrganizationIdAndAgentUserIdAndSessionIdAndState(organizationId,
                agentUserId, REMOTE_SESSION_ID, AgentRunState.RUNNING)).thenReturn(List.of(runningRun(ticketId)));
        when(agentTicketQueryService.findLive(ticketId))
                .thenReturn(Optional.of(AgentTicket.builder().id(ticketId).key("KZN-311").build()));

        listener.onSessionUpdated(event);

        verify(sessionService).linkAgentRunTicket(organizationId, SESSION_ID, "KZN-311");
    }

    /**
     * Running runs whose ticket is deleted, or whose ticket row was removed (no ticket id), link nothing to the
     * session.
     */
    @Test
    void onSessionUpdated_ticketDeletedOrRowRemoved_linksNothing() {
        givenSessionOnTheWeb();
        UUID deletedTicketId = UUID.randomUUID();
        when(agentRunRepository.findAllByOrganizationIdAndAgentUserIdAndSessionIdAndState(organizationId,
                agentUserId, REMOTE_SESSION_ID, AgentRunState.RUNNING))
                .thenReturn(List.of(runningRun(deletedTicketId), runningRun(null)));
        when(agentTicketQueryService.findLive(deletedTicketId)).thenReturn(Optional.empty());

        listener.onSessionUpdated(event);

        verifyNoInteractions(sessionService);
    }

    /**
     * An update of a session that has no remote link on the web reads no runs and links nothing.
     */
    @Test
    void onSessionUpdated_sessionNotOnTheWeb_linksNothing() {
        when(sessionQueryService.findRemoteLink(organizationId, SESSION_ID)).thenReturn(Optional.empty());

        listener.onSessionUpdated(event);

        verifyNoInteractions(agentRunRepository, sessionService);
    }

    /**
     * An update without a last event time, as a deleted session sends, reads no session and no runs and links nothing.
     */
    @Test
    void onSessionUpdated_sessionDeleted_readsNothing() {
        listener.onSessionUpdated(new SessionUpdatedEvent(organizationId, SESSION_ID, null));

        verifyNoInteractions(sessionQueryService, agentRunRepository, sessionService);
    }

    /**
     * A failure while reading the run's ticket is logged at error with the organization and session and is not
     * re-thrown, because the batch has committed and the next batch of the session asks for the link again.
     */
    @Test
    void onSessionUpdated_linkFails_logsTheFailureAtErrorWithoutRethrowing() {
        givenSessionOnTheWeb();
        UUID ticketId = UUID.randomUUID();
        when(agentRunRepository.findAllByOrganizationIdAndAgentUserIdAndSessionIdAndState(organizationId,
                agentUserId, REMOTE_SESSION_ID, AgentRunState.RUNNING)).thenReturn(List.of(runningRun(ticketId)));
        IllegalStateException failure = new IllegalStateException("database down");
        when(agentTicketQueryService.findLive(ticketId)).thenThrow(failure);

        assertDoesNotThrow(() -> listener.onSessionUpdated(event));

        verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                eq(AgentRunListenerLogConstant.SESSION_TICKET_LINK_FAILED), same(failure), eq(organizationId),
                eq(SESSION_ID));
    }
}
