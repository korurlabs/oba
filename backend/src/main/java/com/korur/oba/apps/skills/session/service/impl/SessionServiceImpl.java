package com.korur.oba.apps.skills.session.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.session.constant.SessionConstant;
import com.korur.oba.apps.skills.session.constant.service.SessionServiceLogConstant;
import com.korur.oba.apps.skills.session.dto.request.SessionLinkCreateRequest;
import com.korur.oba.apps.skills.session.dto.response.SessionLinkResponse;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.entity.SessionLink;
import com.korur.oba.apps.skills.session.enums.SessionLinkKind;
import com.korur.oba.apps.skills.session.event.SessionUpdatedEvent;
import com.korur.oba.apps.skills.session.mapper.SessionMapper;
import com.korur.oba.apps.skills.session.repository.SessionLinkRepository;
import com.korur.oba.apps.skills.session.repository.SessionRepository;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.apps.skills.session.service.SessionService;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;

@Service
@RequiredArgsConstructor
public class SessionServiceImpl implements SessionService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(SessionServiceImpl.class);
    private static final Pattern KAZAN_TICKET = Pattern.compile(SessionConstant.KAZAN_TICKET_PATTERN);
    private static final Pattern PULL_REQUEST_URL = Pattern.compile(SessionConstant.PULL_REQUEST_URL_PATTERN);

    private final SessionRepository sessionRepository;
    private final SessionLinkRepository sessionLinkRepository;
    private final SessionQueryService sessionQueryService;
    private final UserAccessHelper userAccessHelper;
    private final AgentValidator agentValidator;
    private final RepositoryQueryService repositoryQueryService;
    private final SessionMapper sessionMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public SessionLinkResponse addLink(User user, UUID organizationId, String sessionId, SessionLinkCreateRequest request) {
        // A session the caller may not read answers 404 and gets no link.
        Session session = sessionQueryService.getReadableEntityBySessionId(user, organizationId, sessionId);
        String reference = request.reference().strip();
        String url = urlOf(session, request.kind(), reference);

        int added = sessionLinkRepository.insertManualLinkIfAbsent(session.getId(), request.kind().name(), reference, url, user.getId());
        SessionLink link = sessionLinkRepository.findBySession_IdAndKindAndReference(session.getId(), request.kind(), reference)
                .orElseThrow(() -> new IllegalStateException(SessionServiceLogConstant.LINK_MISSING_AFTER_INSERT.formatted(
                        request.kind(), reference, session.getId())));
        if (added == 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.LINK_ALREADY_PRESENT,
                    session.getId(), request.kind(), reference);
            return sessionMapper.toLinkResponse(link);
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.LINK_ADDED,
                user.getId(), request.kind(), reference, session.getId());
        publishUpdated(session);
        return sessionMapper.toLinkResponse(link);
    }

    @Override
    @Transactional
    public void removeLink(User user, UUID organizationId, String sessionId, UUID linkId) {
        // A session the caller may not read answers 404 and keeps its links.
        Session session = sessionQueryService.getReadableEntityBySessionId(user, organizationId, sessionId);
        SessionLink link = sessionLinkRepository.findByIdAndSession_Id(linkId, session.getId()).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.LINK_NOT_FOUND,
                    linkId, session.getId(), organizationId);
            return new NotFoundException(ExceptionDomainSkillsError.NOT_RESOURCE_FOUND,
                    Map.of(SessionConstant.FIELD_LINK_ID, linkId));
        });
        sessionLinkRepository.delete(link);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.LINK_REMOVED, user.getId(), linkId, session.getId());
        publishUpdated(session);
    }

    @Override
    @Transactional
    public void linkAgentRunTicket(UUID organizationId, String sessionId, String ticketKey) {
        Optional<Session> found = sessionQueryService.findEntityBySessionId(organizationId, sessionId);
        if (found.isEmpty()) {
            // Deleted since the update that triggered the link; a deleted session has no links to keep.
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.AGENT_RUN_LINK_SESSION_GONE,
                    sessionId, organizationId);
            return;
        }
        Session session = found.get();
        if (!KAZAN_TICKET.matcher(ticketKey).matches()) {
            // The recorder skips a ticket of another shape too; the link would point nowhere.
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.AGENT_RUN_LINK_KEY_INVALID,
                    ticketKey, session.getId());
            return;
        }
        int added = sessionLinkRepository.insertAgentRunLinkIfAbsent(session.getId(), SessionLinkKind.KAZAN_TICKET.name(),
                ticketKey, ticketUrlOf(session, ticketKey));
        if (added == 0) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.AGENT_RUN_LINK_ADDED,
                ticketKey, session.getId());
        publishUpdated(session);
    }

    @Override
    @Transactional
    public void deleteSession(User user, UUID organizationId, String sessionId) {
        // The transcript is the record of what a run did, so an agent never erases one, not even its own.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_SESSION_DELETE);
        // A session the caller may not read answers 404 before the delete rule, so its id stays secret.
        Session session = sessionQueryService.getReadableEntityBySessionId(user, organizationId, sessionId);
        // An agent's owner reads the agent's sessions but may not delete them: ADMIN or the session's user only.
        userAccessHelper.requireAdminOrSelf(user, organizationId, session.getUserId());

        // The events, subagents, skills, handoffs and links go with the session by ON DELETE CASCADE.
        sessionRepository.delete(session);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.SESSION_DELETED,
                user.getId(), session.getId(), sessionId, organizationId);
        // A null last event tells the stream's clients the session is gone.
        eventPublisher.publishEvent(new SessionUpdatedEvent(organizationId, sessionId, session.getUserId(), null));
    }

    @Override
    @Transactional
    public int deleteExpiredSessions(Instant now) {
        return sessionRepository.deleteExpired(now, SessionConstant.AGENT_SESSION_RETENTION_DAYS);
    }

    /**
     * The URL of a manual link, after checking the reference fits its kind. A ticket's URL comes
     * from the repository's template, as the recorder's do, and is left out when it would not fit
     * the column.
     */
    private String urlOf(Session session, SessionLinkKind kind, String reference) {
        if (kind == SessionLinkKind.KAZAN_TICKET) {
            if (!KAZAN_TICKET.matcher(reference).matches()) {
                throw invalidReference(session, kind, reference, SessionConstant.LINK_RULE_KAZAN_TICKET);
            }
            return ticketUrlOf(session, reference);
        }
        if (!PULL_REQUEST_URL.matcher(reference).matches()) {
            throw invalidReference(session, kind, reference, SessionConstant.LINK_RULE_PULL_REQUEST);
        }
        return reference;
    }

    /**
     * The URL of a ticket link: the repository's template with the key filled in, as the recorder's links
     * have, left out when the repository has no template or the URL would not fit the column.
     */
    private String ticketUrlOf(Session session, String ticketKey) {
        String template = repositoryQueryService.getEntityById(session.getOrganizationId(), session.getRepositoryId())
                .getTicketUrlTemplate();
        String url = template == null ? null : template.replace(SessionConstant.TICKET_URL_KEY_PLACEHOLDER, ticketKey);
        return url != null && url.length() > SessionConstant.LINK_URL_MAX_LENGTH ? null : url;
    }

    private ValidationException invalidReference(Session session, SessionLinkKind kind, String reference, String rule) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.LINK_REFERENCE_INVALID,
                kind, reference, session.getId(), rule);
        return new ValidationException(ExceptionDomainSkillsError.VAL_LINK_REFERENCE_INVALID,
                Map.of(SessionConstant.FIELD_KIND, kind.name(), SessionConstant.FIELD_RULE, rule));
    }

    private void publishUpdated(Session session) {
        eventPublisher.publishEvent(new SessionUpdatedEvent(session.getOrganizationId(), session.getSessionId(), session.getUserId(),
                session.getLastEventAt()));
    }
}
