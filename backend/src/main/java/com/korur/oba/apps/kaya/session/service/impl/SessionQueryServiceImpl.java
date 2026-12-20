package com.korur.oba.apps.kaya.session.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.kaya.account.entity.Account;
import com.korur.oba.apps.kaya.account.service.AccountQueryService;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.machine.service.MachineQueryService;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.session.constant.SessionConstant;
import com.korur.oba.apps.kaya.session.constant.service.SessionServiceLogConstant;
import com.korur.oba.apps.kaya.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.kaya.session.dto.projection.SessionMachineUserProjection;
import com.korur.oba.apps.kaya.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.kaya.session.dto.request.SessionQueryRequest;
import com.korur.oba.apps.kaya.session.dto.response.SessionDetailResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionFiltersResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.kaya.session.dto.response.SessionListResponse;
import com.korur.oba.apps.kaya.session.dto.response.embedded.SessionFilterMachineResponse;
import com.korur.oba.apps.kaya.session.dto.response.embedded.SessionFilterUserResponse;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.apps.kaya.session.entity.SessionHandoffSnapshot;
import com.korur.oba.apps.kaya.session.entity.SessionLink;
import com.korur.oba.apps.kaya.session.mapper.SessionMapper;
import com.korur.oba.apps.kaya.session.repository.SessionEventRepository;
import com.korur.oba.apps.kaya.session.repository.SessionHandoffSnapshotRepository;
import com.korur.oba.apps.kaya.session.repository.SessionLinkRepository;
import com.korur.oba.apps.kaya.session.repository.SessionRepository;
import com.korur.oba.apps.kaya.session.repository.SessionSkillUseRepository;
import com.korur.oba.apps.kaya.session.repository.SessionSubagentRepository;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.apps.kaya.session.specification.SessionSpecification;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SessionQueryServiceImpl implements SessionQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(SessionQueryServiceImpl.class);

    private final SessionRepository sessionRepository;
    private final SessionEventRepository sessionEventRepository;
    private final SessionLinkRepository sessionLinkRepository;
    private final SessionSubagentRepository sessionSubagentRepository;
    private final SessionSkillUseRepository sessionSkillUseRepository;
    private final SessionHandoffSnapshotRepository sessionHandoffSnapshotRepository;
    private final RepositoryQueryService repositoryQueryService;
    private final KayaUserQueryService kayaUserQueryService;
    private final AccountQueryService accountQueryService;
    private final MachineQueryService machineQueryService;
    private final ReleaseQueryService releaseQueryService;
    private final OrganizationAccessQueryService organizationAccessQueryService;
    private final UserAccessHelper userAccessHelper;
    private final SessionMapper sessionMapper;
    private final LoggingService loggingService;
    private final SortResolver sortResolver;

    @Override
    public SessionReaderInternal getReader(User user, UUID organizationId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.READING_READER);
        // An OWNER or ADMIN reads every session of the organization.
        boolean readsEverySession = organizationAccessQueryService.verifyTenantAccess(user, organizationId).getRole()
                .isAtLeast(OrganizationMemberRole.ADMIN);
        // Anyone else reads their own sessions and those of the agents they own now.
        Set<UUID> readableUserIds = findReadableUserIds(user, organizationId, readsEverySession);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.READER_DECIDED,
                readsEverySession, readableUserIds);
        return new SessionReaderInternal(readsEverySession, readableUserIds);
    }

    @Override
    public Page<SessionListResponse> listSessions(User user, UUID organizationId, SessionQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.LISTING_SESSIONS, organizationId, request);

        // Only the sessions the caller may read are listed and counted; the filters narrow those.
        SessionReaderInternal reader = getReader(user, organizationId);
        Pageable pageable = sortResolver.toPageable(request);
        // An account filter keeps the sessions that ran under that account of the organization.
        Account filteredAccount = findFilteredAccount(organizationId, request.getAccountId());
        Page<Session> sessions = sessionRepository.findAll(
                SessionSpecification.readableBy(organizationId, reader).and(SessionSpecification.filterBy(filteredAccount, request)),
                pageable);

        // The names and links of the whole page come in a few queries instead of a few per session.
        List<Session> content = sessions.getContent();
        Map<UUID, String> repositoryNames = repositoryNames(organizationId);
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNames(organizationId, userIdsOf(content));
        Map<UUID, String> machineNames = machineQueryService.getMachineNames(organizationId,
                content.stream().map(Session::getMachineId).collect(Collectors.toSet()));
        Map<UUID, List<SessionLink>> linksBySession = content.isEmpty()
                ? Map.of()
                : sessionLinkRepository.findBySession_IdInOrderByKindAscReferenceAsc(content.stream().map(Session::getId).toList())
                        .stream().collect(Collectors.groupingBy(link -> link.getSession().getId()));
        // Whether each named user is a person or an agent, read once for the page.
        Map<UUID, UserKind> userKinds = kayaUserQueryService.getKinds(userNames.keySet());
        // The account each session ran under, read in one query for the page.
        Map<UUID, UUID> accountOfEachSession = findAccountEachSessionRanUnder(organizationId, content);
        // The sessions of the page that wait for their user's next prompt, decided in one query.
        Set<String> waitingSessions = findWaitingSessionIds(organizationId, selectClaudeSessions(content));

        return sessions.map(session -> sessionMapper.toListResponse(session,
                repositoryNames.get(session.getRepositoryId()),
                userNames.get(session.getUserId()),
                machineNames.get(session.getMachineId()),
                session.getIdentityConflictUserId() == null ? null : userNames.get(session.getIdentityConflictUserId()),
                linksBySession.getOrDefault(session.getId(), List.of()),
                selectKind(session.getUserId(), userKinds),
                selectKind(session.getIdentityConflictUserId(), userKinds),
                accountOfEachSession.get(session.getId()),
                waitingSessions.contains(session.getSessionId())));
    }

    @Override
    public SessionFiltersResponse getFilters(User user, UUID organizationId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.READING_FILTERS, organizationId);

        // The options come from the sessions the caller may read, so no option names another member's session.
        SessionReaderInternal reader = getReader(user, organizationId);
        boolean readsEverySession = reader.readsEverySession();
        Set<UUID> readableUserIds = reader.userIds();
        List<UUID> userIds = sessionRepository.findDistinctUserIds(organizationId, readsEverySession, readableUserIds);
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNames(organizationId, userIds);
        List<SessionFilterUserResponse> users = userIds.stream()
                .map(id -> sessionMapper.toFilterUserResponse(id, userNames.get(id)))
                .sorted(Comparator.comparing(SessionFilterUserResponse::displayName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(SessionFilterUserResponse::id))
                .toList();

        // A machine belongs to one user, so each machine appears with one user; the first row is kept
        // should a session ever disagree.
        Map<UUID, UUID> userByMachine = sessionRepository.findDistinctMachineUsers(organizationId, readsEverySession, readableUserIds).stream()
                .collect(Collectors.toMap(SessionMachineUserProjection::getMachineId, SessionMachineUserProjection::getUserId,
                        (first, second) -> first));
        Map<UUID, String> machineNames = machineQueryService.getMachineNames(organizationId, userByMachine.keySet());
        List<SessionFilterMachineResponse> machines = userByMachine.entrySet().stream()
                .map(entry -> sessionMapper.toFilterMachineResponse(entry.getKey(), machineNames.get(entry.getKey()), entry.getValue()))
                .sorted(Comparator.comparing(SessionFilterMachineResponse::machineName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(SessionFilterMachineResponse::id))
                .toList();

        return sessionMapper.toFiltersResponse(users, machines, sessionRepository.findDistinctModels(organizationId, readsEverySession, readableUserIds),
                sessionMapper.toFilterSubscriptionResponses(
                        sessionRepository.findSubscriptions(organizationId, readsEverySession, readableUserIds)));
    }

    @Override
    public SessionDetailResponse getSession(User user, UUID organizationId, String sessionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.READING_SESSION, sessionId, organizationId);
        Session session = getReadableEntityBySessionId(user, organizationId, sessionId);

        Set<UUID> userIds = userIdsOf(List.of(session));
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNames(organizationId, userIds);
        String machineName = machineQueryService.getMachineNames(organizationId, List.of(session.getMachineId())).get(session.getMachineId());
        UUID sessionRowId = session.getId();
        // Whether the session's users are people or agents, and the account it ran under.
        Map<UUID, UserKind> userKinds = kayaUserQueryService.getKinds(userNames.keySet());
        Map<UUID, UUID> accountOfEachSession = findAccountEachSessionRanUnder(organizationId, List.of(session));
        return sessionMapper.toDetailResponse(session,
                repositoryNames(organizationId).get(session.getRepositoryId()),
                userNames.get(session.getUserId()),
                machineName,
                session.getIdentityConflictUserId() == null ? null : userNames.get(session.getIdentityConflictUserId()),
                sessionLinkRepository.findBySession_IdOrderByKindAscReferenceAsc(sessionRowId),
                sessionSubagentRepository.findBySession_IdOrderByStartedAtAscAgentIdAsc(sessionRowId),
                sessionSkillUseRepository.findBySession_IdOrderByFirstUsedAtAscSkillAsc(sessionRowId),
                sessionHandoffSnapshotRepository.findBySession_IdOrderByPathAsc(sessionRowId),
                session.getReleaseId() == null ? null
                        : releaseQueryService.getEntityById(organizationId, session.getReleaseId()).getNumber(),
                selectKind(session.getUserId(), userKinds),
                selectKind(session.getIdentityConflictUserId(), userKinds),
                accountOfEachSession.get(session.getId()));
    }

    @Override
    public List<Map<String, Object>> getEvents(User user, UUID organizationId, String sessionId, long afterSeq) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.READING_EVENTS, sessionId, afterSeq, organizationId);
        Session session = getReadableEntityBySessionId(user, organizationId, sessionId);
        return sessionMapper.toEventResponses(sessionEventRepository.findBySession_IdAndSeqGreaterThanOrderBySeqAsc(session.getId(),
                Math.max(afterSeq, 0L)));
    }

    @Override
    public List<SessionHandoffResponse> getHandoffs(User user, UUID organizationId, String sessionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.READING_HANDOFFS, sessionId, organizationId);
        Session session = getReadableEntityBySessionId(user, organizationId, sessionId);
        return sessionMapper.toHandoffResponses(sessionHandoffSnapshotRepository.findBySession_IdOrderByPathAsc(session.getId()));
    }

    @Override
    public List<SessionHandoffResponse> getHandoffs(UUID organizationId, String sessionId) {
        Session session = getEntityBySessionId(organizationId, sessionId);
        return sessionMapper.toHandoffResponses(sessionHandoffSnapshotRepository.findBySession_IdOrderByPathAsc(session.getId()));
    }

    @Override
    public Session getReadableEntityBySessionId(User user, UUID organizationId, String sessionId) {
        // The session within the organization; an unknown id or one of another organization answers 404.
        Session session = getEntityBySessionId(organizationId, sessionId);
        // Whose sessions the caller may read.
        SessionReaderInternal reader = getReader(user, organizationId);
        // A session the caller may not read answers the same 404 as an unknown one, so its id stays secret.
        requireReadable(reader, session);
        return session;
    }

    @Override
    public Session getEntityBySessionId(UUID organizationId, String sessionId) {
        // Looked up within the organization, so a session of another organization answers the same
        // 404 as an unknown session id.
        return sessionRepository.findByOrganizationIdAndSessionId(organizationId, sessionId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.SESSION_NOT_FOUND, sessionId, organizationId);
            return new NotFoundException(ExceptionDomainKayaError.NOT_RESOURCE_FOUND,
                    Map.of(SessionConstant.FIELD_SESSION_ID, sessionId));
        });
    }

    @Override
    public Optional<Session> findEntityBySessionId(UUID organizationId, String sessionId) {
        return sessionRepository.findByOrganizationIdAndSessionId(organizationId, sessionId);
    }

    @Override
    public Map<String, Session> findEntitiesBySessionIds(UUID organizationId, Collection<String> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return Map.of();
        }
        return sessionRepository.findByOrganizationIdAndSessionIdIn(organizationId, sessionIds).stream()
                .collect(Collectors.toMap(Session::getSessionId, Function.identity()));
    }

    @Override
    public List<SessionRemoteLinkProjection> findRemoteLinks(UUID organizationId, Collection<UUID> userIds,
            Collection<String> remoteSessionIds) {
        if (userIds == null || userIds.isEmpty() || remoteSessionIds == null || remoteSessionIds.isEmpty()) {
            return List.of();
        }
        return sessionRepository.findRemoteLinks(organizationId, Set.copyOf(userIds), Set.copyOf(remoteSessionIds));
    }

    @Override
    public Optional<SessionRemoteLinkProjection> findRemoteLink(UUID organizationId, String sessionId) {
        return sessionRepository.findRemoteLink(organizationId, sessionId);
    }

    @Override
    public Set<String> findWaitingSessionIds(UUID organizationId, Collection<String> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(sessionRepository.findWaitingSessionIds(organizationId, Set.copyOf(sessionIds)));
    }

    @Override
    public List<SessionHandoffResponse> findFeatureHandoffs(SessionReaderInternal reader, UUID organizationId,
            UUID repositoryId, String feature) {
        if (feature == null || feature.isBlank()) {
            return List.of();
        }
        // Only snapshots of sessions the reader may read; the newest of those stands for each path.
        List<SessionHandoffSnapshot> snapshots = sessionHandoffSnapshotRepository.findAll(
                SessionSpecification.featureHandoffSnapshots(reader, organizationId, repositoryId, feature));
        // Several sessions may have written the same handoff; the newest capture is its current truth.
        Map<String, SessionHandoffSnapshot> newestByPath = new LinkedHashMap<>();
        for (SessionHandoffSnapshot snapshot : snapshots) {
            newestByPath.merge(snapshot.getPath(), snapshot,
                    (kept, other) -> other.getCapturedAt().isAfter(kept.getCapturedAt()) ? other : kept);
        }
        return sessionMapper.toHandoffResponses(newestByPath.values().stream()
                .sorted(Comparator.comparing(SessionHandoffSnapshot::getPath))
                .toList());
    }

    @Override
    public Map<UUID, Session> findEntitiesByIds(UUID organizationId, Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        // Filtered by organization after the read, so an id of another organization stays unknown.
        return sessionRepository.findAllById(Set.copyOf(ids)).stream()
                .filter(session -> session.getOrganizationId().equals(organizationId))
                .collect(Collectors.toMap(Session::getId, Function.identity()));
    }

    /**
     * The users whose sessions the caller may read: always the caller, and for anyone below ADMIN also
     * the agents they own now. The caller is in it for an ADMIN too, so the list is never empty and an
     * IN clause built from it stays valid SQL.
     */
    private Set<UUID> findReadableUserIds(User user, UUID organizationId, boolean readsEverySession) {
        Set<UUID> readableUserIds = new HashSet<>();
        readableUserIds.add(user.getId());
        if (!readsEverySession) {
            readableUserIds.addAll(userAccessHelper.findOwnedAgentIds(user, organizationId));
        }
        return Set.copyOf(readableUserIds);
    }

    /**
     * Refuses a session the reader may not read with the not-found answer of an unknown session id.
     */
    private void requireReadable(SessionReaderInternal reader, Session session) {
        if (reader.canRead(session.getUserId())) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SessionServiceLogConstant.SESSION_NOT_READABLE,
                session.getSessionId());
        throw new NotFoundException(ExceptionDomainKayaError.NOT_RESOURCE_FOUND,
                Map.of(SessionConstant.FIELD_SESSION_ID, session.getSessionId()));
    }

    /**
     * The organization's repositories by id; an organization has a handful, so one list read is
     * cheaper than resolving each session's repository.
     */
    private Map<UUID, String> repositoryNames(UUID organizationId) {
        return repositoryQueryService.getRepositories(organizationId).stream()
                .collect(Collectors.toMap(RepositoryResponse::id, RepositoryResponse::name, (first, second) -> first));
    }

    /**
     * The account the list is filtered by, looked up through {@link AccountQueryService#findEntityById}; null
     * without an account filter, and null for an account the organization does not have.
     */
    private Account findFilteredAccount(UUID organizationId, UUID accountId) {
        // Without an account filter no account is looked up.
        if (accountId == null) {
            return null;
        }
        return accountQueryService.findEntityById(organizationId, accountId).orElse(null);
    }

    /**
     * The Kaya account each session ran under, by session row id. Sessions hold no account id, so a session
     * matches the account whose email and provider organization equal the ones it copied when it started,
     * null matching null; the unique key of an account makes that at most one. A session without an
     * account, or whose account was removed, has no entry.
     */
    private Map<UUID, UUID> findAccountEachSessionRanUnder(UUID organizationId, List<Session> sessions) {
        Set<String> accountEmails = new HashSet<>();
        // Collect the account emails of the sessions; a session that reported no account adds none.
        for (Session session : sessions) {
            if (session.getAccountEmail() != null) {
                accountEmails.add(session.getAccountEmail());
            }
        }
        List<Account> accounts = accountQueryService.findEntitiesByEmails(organizationId, accountEmails);
        Map<UUID, UUID> accountOfEachSession = new HashMap<>();
        // Pair every session with the account of the same email and provider organization.
        for (Session session : sessions) {
            for (Account account : accounts) {
                if (account.getAccountEmail().equals(session.getAccountEmail())
                        && Objects.equals(account.getAccountOrganizationUuid(), session.getAccountOrganizationUuid())) {
                    accountOfEachSession.put(session.getId(), account.getId());
                }
            }
        }
        return accountOfEachSession;
    }

    /** The Claude Code session ids of the page, for the one query that decides which of them wait. */
    private static List<String> selectClaudeSessions(List<Session> sessions) {
        List<String> claudeSessionIds = new ArrayList<>();
        // Every session of the page is asked about.
        for (Session session : sessions) {
            claudeSessionIds.add(session.getSessionId());
        }
        return claudeSessionIds;
    }

    /** The kind of a user the session names; null when it names no such user or the user is no longer known. */
    private static UserKind selectKind(UUID userId, Map<UUID, UserKind> userKinds) {
        // A session without such a user, such as one without an identity conflict, names no kind.
        if (userId == null) {
            return null;
        }
        return userKinds.get(userId);
    }

    /**
     * The users the sessions name: their own and the holders of a conflicting identity.
     */
    private static Set<UUID> userIdsOf(List<Session> sessions) {
        Set<UUID> ids = new HashSet<>();
        for (Session session : sessions) {
            ids.add(session.getUserId());
            if (session.getIdentityConflictUserId() != null) {
                ids.add(session.getIdentityConflictUserId());
            }
        }
        return ids;
    }
}
