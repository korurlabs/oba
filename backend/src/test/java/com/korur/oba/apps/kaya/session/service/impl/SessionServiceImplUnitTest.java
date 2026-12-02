package com.korur.oba.apps.kaya.session.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.apps.kaya.session.event.SessionUpdatedEvent;
import com.korur.oba.apps.kaya.session.mapper.SessionMapper;
import com.korur.oba.apps.kaya.session.repository.SessionLinkRepository;
import com.korur.oba.apps.kaya.session.repository.SessionRepository;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The ticket link Kaya writes on the session that records an agent run: the recorder's key rule and URL rule,
 * added once, and announced to the live stream only when it is new.
 */
@ExtendWith(MockitoExtension.class)
class SessionServiceImplUnitTest {

    private static final String SESSION_ID = "sess-1";
    private static final String TICKET_KEY = "KZN-311";

    @Mock
    private SessionLinkRepository sessionLinkRepository;
    @Mock
    private SessionQueryService sessionQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private SessionServiceImpl sessionService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID repositoryId = UUID.randomUUID();
    private final Instant lastEventAt = Instant.parse("2026-12-01T09:00:00Z");
    private Session session;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        sessionService = new SessionServiceImpl(mock(SessionRepository.class), sessionLinkRepository,
                sessionQueryService, mock(UserAccessHelper.class), mock(AgentValidator.class), repositoryQueryService,
                mock(SessionMapper.class), eventPublisher, loggingService);
        session = Session.builder().organizationId(organizationId).repositoryId(repositoryId).sessionId(SESSION_ID)
                .lastEventAt(lastEventAt).build();
        session.setId(UUID.randomUUID());
    }

    private void givenTicketUrlTemplate(String template) {
        when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.of(session));
        when(repositoryQueryService.getEntityById(organizationId, repositoryId))
                .thenReturn(Repository.builder().ticketUrlTemplate(template).build());
    }

    @Test
    void linkAgentRunTicket_newLink_addsItWithTheRepositoryUrlAndAnnouncesTheSession() {
        givenTicketUrlTemplate("https://kazan.example.com/tickets/{key}");
        when(sessionLinkRepository.insertAgentRunLinkIfAbsent(session.getId(), "KAZAN_TICKET", TICKET_KEY,
                "https://kazan.example.com/tickets/KZN-311")).thenReturn(1);

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verify(eventPublisher).publishEvent(new SessionUpdatedEvent(organizationId, SESSION_ID, lastEventAt));
    }

    @Test
    void linkAgentRunTicket_linkAlreadyPresent_announcesNothing() {
        givenTicketUrlTemplate("https://kazan.example.com/tickets/{key}");
        when(sessionLinkRepository.insertAgentRunLinkIfAbsent(any(), anyString(), anyString(), anyString()))
                .thenReturn(0);

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void linkAgentRunTicket_repositoryWithoutTemplate_addsTheLinkWithoutUrl() {
        givenTicketUrlTemplate(null);
        when(sessionLinkRepository.insertAgentRunLinkIfAbsent(session.getId(), "KAZAN_TICKET", TICKET_KEY, null))
                .thenReturn(1);

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verify(sessionLinkRepository).insertAgentRunLinkIfAbsent(session.getId(), "KAZAN_TICKET", TICKET_KEY, null);
    }

    @Test
    void linkAgentRunTicket_urlLongerThanTheColumn_addsTheLinkWithoutUrl() {
        givenTicketUrlTemplate("https://kazan.example.com/" + "a".repeat(500) + "/{key}");

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verify(sessionLinkRepository).insertAgentRunLinkIfAbsent(any(), anyString(), anyString(), isNull());
    }

    @Test
    void linkAgentRunTicket_keyThatIsNoTicketKey_addsNothing() {
        when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.of(session));

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, "not a key");

        verifyNoInteractions(sessionLinkRepository, repositoryQueryService, eventPublisher);
    }

    @Test
    void linkAgentRunTicket_sessionGone_addsNothing() {
        when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.empty());

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verifyNoInteractions(sessionLinkRepository, repositoryQueryService, eventPublisher);
    }
}
