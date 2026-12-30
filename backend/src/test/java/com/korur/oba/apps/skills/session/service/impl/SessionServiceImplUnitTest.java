package com.korur.oba.apps.skills.session.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.session.dto.request.SessionLinkCreateRequest;
import com.korur.oba.apps.skills.session.enums.SessionLinkKind;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.event.SessionUpdatedEvent;
import com.korur.oba.apps.skills.session.mapper.SessionMapper;
import com.korur.oba.apps.skills.session.repository.SessionLinkRepository;
import com.korur.oba.apps.skills.session.repository.SessionRepository;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The ticket link Skills writes on the session that records an agent run: the recorder's key rule and URL rule,
 * added once, and announced to the live stream only when it is new.
 */
@ExtendWith(MockitoExtension.class)
class SessionServiceImplUnitTest {

    private static final String SESSION_ID = "sess-1";
    private static final String TICKET_KEY = "KZN-311";

    @Mock
    private SessionRepository sessionRepository;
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
    private final UUID userId = UUID.randomUUID();
    private final Instant lastEventAt = Instant.parse("2026-12-01T09:00:00Z");
    private Session session;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        sessionService = new SessionServiceImpl(sessionRepository, sessionLinkRepository,
                sessionQueryService, mock(UserAccessHelper.class), mock(AgentValidator.class), repositoryQueryService,
                mock(SessionMapper.class), eventPublisher, loggingService);
        session = Session.builder().organizationId(organizationId).repositoryId(repositoryId).sessionId(SESSION_ID)
                .userId(userId).lastEventAt(lastEventAt).build();
        session.setId(UUID.randomUUID());
    }

    private void givenTicketUrlTemplate(String template) {
        when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.of(session));
        when(repositoryQueryService.getEntityById(organizationId, repositoryId))
                .thenReturn(Repository.builder().ticketUrlTemplate(template).build());
    }

    /**
     * A new ticket link is added as a Kazan ticket link whose URL is the repository's template with the key filled in,
     * and the session's update is announced with its last event time.
     */
    @Test
    void linkAgentRunTicket_newLink_addsItWithTheRepositoryUrlAndAnnouncesTheSession() {
        givenTicketUrlTemplate("https://kazan.example.com/tickets/{key}");
        when(sessionLinkRepository.insertAgentRunLinkIfAbsent(session.getId(), "KAZAN_TICKET", TICKET_KEY,
                "https://kazan.example.com/tickets/KZN-311")).thenReturn(1);

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verify(eventPublisher).publishEvent(new SessionUpdatedEvent(organizationId, SESSION_ID, userId, lastEventAt));
    }

    /**
     * When the link is already present and the insert adds no row, no session update is announced.
     */
    @Test
    void linkAgentRunTicket_linkAlreadyPresent_announcesNothing() {
        givenTicketUrlTemplate("https://kazan.example.com/tickets/{key}");
        when(sessionLinkRepository.insertAgentRunLinkIfAbsent(any(), anyString(), anyString(), anyString()))
                .thenReturn(0);

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verify(eventPublisher, never()).publishEvent(any());
    }

    /**
     * A repository without a ticket URL template still gets the ticket link, added without a URL.
     */
    @Test
    void linkAgentRunTicket_repositoryWithoutTemplate_addsTheLinkWithoutUrl() {
        givenTicketUrlTemplate(null);
        when(sessionLinkRepository.insertAgentRunLinkIfAbsent(session.getId(), "KAZAN_TICKET", TICKET_KEY, null))
                .thenReturn(1);

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verify(sessionLinkRepository).insertAgentRunLinkIfAbsent(session.getId(), "KAZAN_TICKET", TICKET_KEY, null);
    }

    /**
     * A filled-in URL longer than the column holds is left out, and the ticket link is added without a URL.
     */
    @Test
    void linkAgentRunTicket_urlLongerThanTheColumn_addsTheLinkWithoutUrl() {
        givenTicketUrlTemplate("https://kazan.example.com/" + "a".repeat(500) + "/{key}");

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verify(sessionLinkRepository).insertAgentRunLinkIfAbsent(any(), anyString(), anyString(), isNull());
    }

    /**
     * A key that does not have the shape of a ticket key adds no link, reads no repository and announces nothing, since
     * the link would point nowhere.
     */
    @Test
    void linkAgentRunTicket_keyThatIsNoTicketKey_addsNothing() {
        when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.of(session));

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, "not a key");

        verifyNoInteractions(sessionLinkRepository, repositoryQueryService, eventPublisher);
    }

    /**
     * When the session no longer exists, no link is added, no repository is read and nothing is announced.
     */
    @Test
    void linkAgentRunTicket_sessionGone_addsNothing() {
        when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.empty());

        sessionService.linkAgentRunTicket(organizationId, SESSION_ID, TICKET_KEY);

        verifyNoInteractions(sessionLinkRepository, repositoryQueryService, eventPublisher);
    }

    private void givenUnreadableSession(User caller) {
        when(sessionQueryService.getReadableEntityBySessionId(caller, organizationId, SESSION_ID))
                .thenThrow(new NotFoundException(
                        com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError.NOT_RESOURCE_FOUND,
                        java.util.Map.of("sessionId", SESSION_ID)));
    }

    @Test
    @DisplayName("A caller who may not read the session adds no link to it")
    void addLink_unreadableSession_throwsNotFoundAndWritesNoLink() {
        User caller = User.builder().id(UUID.randomUUID()).build();
        givenUnreadableSession(caller);
        SessionLinkCreateRequest request = new SessionLinkCreateRequest(SessionLinkKind.KAZAN_TICKET, TICKET_KEY);

        assertThatThrownBy(() -> sessionService.addLink(caller, organizationId, SESSION_ID, request))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(sessionLinkRepository, eventPublisher);
    }

    @Test
    @DisplayName("A caller who may not read the session removes no link from it")
    void removeLink_unreadableSession_throwsNotFoundAndKeepsTheLink() {
        User caller = User.builder().id(UUID.randomUUID()).build();
        givenUnreadableSession(caller);

        assertThatThrownBy(() -> sessionService.removeLink(caller, organizationId, SESSION_ID, UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(sessionLinkRepository, eventPublisher);
    }

    @Test
    @DisplayName("A caller who may not read the session deletes nothing")
    void deleteSession_unreadableSession_throwsNotFoundAndDeletesNothing() {
        User caller = User.builder().id(UUID.randomUUID()).build();
        givenUnreadableSession(caller);

        assertThatThrownBy(() -> sessionService.deleteSession(caller, organizationId, SESSION_ID))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(sessionRepository, eventPublisher);
    }
}
