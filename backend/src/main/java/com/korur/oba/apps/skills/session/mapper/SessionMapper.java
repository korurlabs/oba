package com.korur.oba.apps.skills.session.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.constant.SessionConstant;
import com.korur.oba.apps.skills.session.dto.projection.SessionCountProjection;
import com.korur.oba.apps.skills.session.dto.projection.SessionMachineUserProjection;
import com.korur.oba.apps.skills.session.dto.projection.SessionSubscriptionProjection;
import com.korur.oba.apps.skills.session.dto.response.SessionCountSummaryResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionDetailResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionFiltersResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionHandoffSummaryResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionLinkResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionListResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionSkillUseResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionSubagentResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionUpdatedStreamResponse;
import com.korur.oba.apps.skills.session.dto.response.embedded.SessionFilterMachineResponse;
import com.korur.oba.apps.skills.session.dto.response.embedded.SessionFilterSubscriptionResponse;
import com.korur.oba.apps.skills.session.dto.response.embedded.SessionFilterUserResponse;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.entity.SessionEvent;
import com.korur.oba.apps.skills.session.entity.SessionHandoffSnapshot;
import com.korur.oba.apps.skills.session.entity.SessionLink;
import com.korur.oba.apps.skills.session.entity.SessionSkillUse;
import com.korur.oba.apps.skills.session.entity.SessionSubagent;
import com.korur.oba.apps.skills.session.event.SessionUpdatedEvent;
import com.korur.oba.apps.skills.session.helper.HandoffStatusParser;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Purpose:
 * Maps sessions and their child rows to responses, field by field.
 *
 * Bigger picture:
 * A session names its repository, its user, the holder of a conflicting identity and the release it shipped in, which
 * this mapper reads through {@link RepositoryQueryService}, {@link SkillsUserQueryService} and
 * {@link ReleaseQueryService}, once for a whole page, and the users the session filter offers the same way. The
 * machine names, the account each session ran under and the session's own rows come from the caller, for the
 * reasons given on {@link #toListResponses} and {@link #toFiltersResponse}.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class SessionMapper {

    // Filter options by name, unknown names last, then by id, so the order stays the same between reads.
    private static final Comparator<SessionFilterUserResponse> USERS_BY_NAME_THEN_ID = Comparator
            .comparing(SessionFilterUserResponse::displayName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
            .thenComparing(SessionFilterUserResponse::id);
    private static final Comparator<SessionFilterMachineResponse> MACHINES_BY_NAME_THEN_ID = Comparator
            .comparing(SessionFilterMachineResponse::machineName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
            .thenComparing(SessionFilterMachineResponse::id);

    private final RepositoryQueryService repositoryQueryService;
    private final SkillsUserQueryService skillsUserQueryService;
    private final ReleaseQueryService releaseQueryService;

    /**
     * Purpose:
     * Maps a page of sessions to the tiles of the session wall, in the page's order. Each tile names its
     * repository, its user and the holder of a conflicting identity with their names and whether each is a
     * person or an agent, its machine, the account it ran under, its links, and whether it waits for its user.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.skills.session.service.impl.SessionQueryServiceImpl#listSessions}. The
     * repositories and users of the whole page are read in one lookup per kind, however many sessions it
     * holds. The machine names and the accounts come from the caller because
     * {@link com.korur.oba.apps.skills.machine.service.MachineQueryService} and
     * {@link com.korur.oba.apps.skills.account.service.AccountQueryService} depend on
     * {@link com.korur.oba.apps.skills.session.service.SessionCountQueryService}, which uses this mapper, so
     * calling them from here would make a bean cycle. The links and the waiting sessions come from the
     * caller's read of the session domain's own tables, because a mapper reads no repository and the session
     * query services that could read them use this mapper.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param sessions             the sessions of one organization's page, in the order to keep
     * @param machineNames         the name of each machine the page names, by machine id; a machine that is
     *                             gone has no entry
     * @param accountOfEachSession the account each session ran under, by session row id; a session that
     *                             matches no account has no entry
     * @param links                the pull request and ticket links of the page's sessions, in the order to
     *                             show
     * @param waitingSessionIds    the Claude Code session ids of the page's sessions that wait for their user
     * @return one tile per session, in the same order
     */
    public List<SessionListResponse> toListResponses(List<Session> sessions, Map<UUID, String> machineNames,
            Map<UUID, UUID> accountOfEachSession, List<SessionLink> links, Set<String> waitingSessionIds) {
        // The organization of the page; every session of one page belongs to it
        UUID organizationId = selectOrganizationId(sessions);

        // The names of the repositories the page names, in one lookup
        Map<UUID, String> repositoryNames = findRepositoryNames(organizationId, selectRepositoryIds(sessions));

        // The users of the page, its own and the holders of a conflicting identity, with their names and kinds; a
        // person who left keeps both, since the session they ran stays theirs
        Set<UUID> userIds = selectUserIds(sessions);
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, userIds);
        Map<UUID, UserKind> userKinds = skillsUserQueryService.getKinds(organizationId, userIds);

        // The links each tile shows, in the order the caller read them; a session without links shows none
        Map<UUID, List<SessionLinkResponse>> linksOnEachSession = buildLinksOnEachSession(sessions, links);

        // One tile per session, in the page's order
        return buildListRows(sessions, repositoryNames, userNames, userKinds, machineNames, accountOfEachSession,
                linksOnEachSession, waitingSessionIds);
    }

    /**
     * Purpose:
     * Maps a session to its detail page, with its repository, its user and the holder of a conflicting
     * identity with their names and kinds, its machine, its account, its release, its subagents, skills and
     * handoff files.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.skills.session.service.impl.SessionQueryServiceImpl#getSession}. The repository,
     * the users and the release are read here. The machine name, the account and the child rows come from the
     * caller for the reasons given on {@link #toListResponses}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param session     the session
     * @param machineName the name of its machine; null when the machine is gone
     * @param accountId   the account it ran under; null when none matches
     * @param links       its pull request and ticket links
     * @param subagents   the subagents it started
     * @param skillUses   the skills it used
     * @param handoffs    the newest snapshot of each handoff file it wrote
     * @return the detail
     */
    public SessionDetailResponse toDetailResponse(Session session, String machineName, UUID accountId,
            List<SessionLink> links, List<SessionSubagent> subagents, List<SessionSkillUse> skillUses,
            List<SessionHandoffSnapshot> handoffs) {
        // The name of the session's repository; a session without one names none
        Map<UUID, String> repositoryNames = findRepositoryNames(session.getOrganizationId(),
                selectRepositoryIds(List.of(session)));

        // The session's user and the holder of a conflicting identity, with their names and kinds; a person who
        // left keeps both, since the session they ran stays theirs
        Set<UUID> userIds = selectUserIds(List.of(session));
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(session.getOrganizationId(),
                userIds);
        Map<UUID, UserKind> userKinds = skillsUserQueryService.getKinds(session.getOrganizationId(), userIds);

        // The number of the release the session shipped in; none while it is not released
        Integer releaseNumber = findReleaseNumber(session);

        // The pull requests and tickets linked to the session
        List<SessionLinkResponse> linkResponses = buildLinkResponses(links);

        // The subagents and skills the session used, in the order the caller read them
        List<SessionSubagentResponse> subagentResponses = buildSubagentResponses(subagents);
        List<SessionSkillUseResponse> skillUseResponses = buildSkillUseResponses(skillUses);

        // Each handoff file with the status its text declares, without the text itself
        List<SessionHandoffSummaryResponse> handoffSummaries = buildHandoffSummaries(handoffs);

        // The features are copied out of the session row, so the response no longer refers to the entity
        List<String> features = new ArrayList<>(session.getFeatures());

        return SessionDetailResponse.builder()
                .id(session.getId())
                .sessionId(session.getSessionId())
                .title(session.getTitle())
                .repositoryId(session.getRepositoryId())
                .repositoryName(selectName(session.getRepositoryId(), repositoryNames))
                .userId(session.getUserId())
                .userDisplayName(selectName(session.getUserId(), userNames))
                .userKind(selectKind(session.getUserId(), userKinds))
                .machineId(session.getMachineId())
                .machineName(machineName)
                .identityConflictUserId(session.getIdentityConflictUserId())
                .identityConflictUserDisplayName(selectName(session.getIdentityConflictUserId(), userNames))
                .identityConflictUserKind(selectKind(session.getIdentityConflictUserId(), userKinds))
                .branch(session.getBranch())
                .model(session.getModel())
                .claudeCodeVersion(session.getClaudeCodeVersion())
                .accountEmail(session.getAccountEmail())
                .accountOrganizationUuid(session.getAccountOrganizationUuid())
                .accountId(accountId)
                .accountOrganizationName(session.getAccountOrganizationName())
                .billingType(session.getBillingType())
                .seatTier(session.getSeatTier())
                .startedAt(session.getStartedAt())
                .lastEventAt(session.getLastEventAt())
                .ended(session.isEnded())
                .eventCount(session.getEventCount())
                .features(features)
                .links(linkResponses)
                .sessionTitle(session.getSessionTitle())
                .firstPrompt(session.getFirstPrompt())
                .cwd(session.getCwd())
                .gitAuthorEmail(session.getGitAuthorEmail())
                .subagents(subagentResponses)
                .skillUses(skillUseResponses)
                .handoffs(handoffSummaries)
                .releaseId(session.getReleaseId())
                .releaseNumber(releaseNumber)
                .releaseState(session.getReleaseState())
                .deliveredBy(session.getDeliveredBy())
                .createdAt(session.getCreatedAt())
                .updatedAt(session.getUpdatedAt())
                .build();
    }

    /**
     * Purpose:
     * Maps one pull request or ticket link of a session, field by field.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.session.service.impl.SessionServiceImpl#addLink} for the link a
     * member just added, and by this mapper for the links of a tile and of the detail page, so a link looks the
     * same wherever it shows.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param link the link
     * @return the link response
     */
    public SessionLinkResponse toLinkResponse(SessionLink link) {
        return SessionLinkResponse.builder()
                .id(link.getId())
                .kind(link.getKind())
                .reference(link.getReference())
                .url(link.getUrl())
                .source(link.getSource())
                .createdBy(link.getCreatedBy())
                .createdAt(link.getCreatedAt())
                .build();
    }

    /**
     * Purpose:
     * Maps handoff snapshots to handoff files with their text and the status that text declares, in the given
     * order.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.session.service.impl.SessionQueryServiceImpl} for the handoffs of
     * one session and the newest handoffs of a feature. The status is read from the text by
     * {@link HandoffStatusParser}, so the page and the CLI show the same status the file declares.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param snapshots the snapshots, in the order to show
     * @return one handoff per snapshot, in the same order
     */
    public List<SessionHandoffResponse> toHandoffResponses(List<SessionHandoffSnapshot> snapshots) {
        // Each handoff file with its text and the status that text declares
        return buildHandoffResponses(snapshots);
    }

    /**
     * Purpose:
     * Maps the session count of one user or machine, field by field.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.session.service.impl.SessionCountQueryServiceImpl}, which counts
     * the sessions per user or machine in one query for the people and machines pages. The counted row names
     * nobody by name, so nothing is looked up here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param projection the counted row
     * @return the count summary
     */
    public SessionCountSummaryResponse toCountSummaryResponse(SessionCountProjection projection) {
        return SessionCountSummaryResponse.builder()
                .id(projection.getId())
                .sessions(projection.getSessions())
                .lastEventAt(projection.getLastEventAt())
                .build();
    }

    /**
     * Purpose:
     * Maps the users, machines, models and subscriptions of the sessions a reader may read to the options of the
     * session wall's filters. The users and the machines are sorted by name, unknown names last, then by id.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.skills.session.service.impl.SessionQueryServiceImpl#getFilters}. The users are
     * named here in one lookup, deleted people included. The user ids, the machine rows, the models and the
     * subscriptions are rows of the session domain's own table, which the caller reads with the reader's access
     * rule, so no option names a session the reader may not read. The machine names come from the caller
     * because {@link com.korur.oba.apps.skills.machine.service.MachineQueryService} depends on
     * {@link com.korur.oba.apps.skills.session.service.SessionCountQueryService}, which uses this mapper, so
     * calling it from here would make a bean cycle.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the sessions, the scope of the user lookup
     * @param userIds        the distinct users of the sessions the reader may read
     * @param machineUsers   the machines of those sessions, each with the user of its sessions
     * @param machineNames   the name of each of those machines, by machine id; a machine that is gone has no entry
     * @param models         the distinct models of those sessions, in the order to show
     * @param subscriptions  the subscriptions those sessions ran under, in the order to show
     * @return the filter options
     */
    public SessionFiltersResponse toFiltersResponse(UUID organizationId, List<UUID> userIds,
            List<SessionMachineUserProjection> machineUsers, Map<UUID, String> machineNames, List<String> models,
            List<SessionSubscriptionProjection> subscriptions) {
        // The users by display name, in one lookup; a person who left stays an option, by name, as long as a
        // session of theirs can be read
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, userIds);
        List<SessionFilterUserResponse> users = buildFilterUsers(userIds, userNames);

        // Each machine once, with the user of its sessions and its name
        List<SessionFilterMachineResponse> machines = buildFilterMachines(machineUsers, machineNames);

        // One option per subscription, in the order the caller read them
        List<SessionFilterSubscriptionResponse> subscriptionOptions = buildFilterSubscriptions(subscriptions);

        return SessionFiltersResponse.builder()
                .users(users)
                .machines(machines)
                .models(models)
                .subscriptions(subscriptionOptions)
                .build();
    }

    /**
     * Purpose:
     * Maps the notice that a session received new events, which the session wall uses to refresh that tile.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.session.service.impl.SessionLiveServiceImpl#onSessionUpdated} for
     * the event an ingest or a link change publishes after its commit. The notice copies two values of that
     * event and reads nothing, so it needs no transaction.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param event the event the session's change published
     * @return the notice
     */
    public SessionUpdatedStreamResponse toUpdatedStreamResponse(SessionUpdatedEvent event) {
        return SessionUpdatedStreamResponse.builder()
                .sessionId(event.sessionId())
                .lastEventAt(event.lastEventAt())
                .build();
    }

    /**
     * Purpose:
     * Maps events as the recorder wrote them, in the given order: each payload with seq, at, event and agent_id
     * put back, the shape the session view replays.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.session.service.impl.SessionQueryServiceImpl#getEvents} for the
     * events after the sequence number the viewer already holds. The recorder's payload is returned as it came,
     * so the session view replays it without a Skills-specific shape.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param events the events, in the order to replay
     * @return one map per event, in the same order
     */
    public List<Map<String, Object>> toEventResponses(List<SessionEvent> events) {
        // Each event as the recorder sent it
        return buildEventResponses(events);
    }

    private UUID selectOrganizationId(List<Session> sessions) {
        // An empty page names no organization; its lookups then have no ids and ask nothing
        if (sessions.isEmpty()) {
            return null;
        }
        return sessions.getFirst().getOrganizationId();
    }

    private Set<UUID> selectRepositoryIds(List<Session> sessions) {
        Set<UUID> repositoryIds = new HashSet<>();
        // A session outside a known repository names none; sessions of the same repository name it once
        for (Session session : sessions) {
            if (session.getRepositoryId() != null) {
                repositoryIds.add(session.getRepositoryId());
            }
        }
        return repositoryIds;
    }

    private Set<UUID> selectUserIds(List<Session> sessions) {
        Set<UUID> userIds = new HashSet<>();
        // Each session's own user, and the holder of a conflicting identity where there is one
        for (Session session : sessions) {
            userIds.add(session.getUserId());
            if (session.getIdentityConflictUserId() != null) {
                userIds.add(session.getIdentityConflictUserId());
            }
        }
        return userIds;
    }

    private Map<UUID, String> findRepositoryNames(UUID organizationId, Set<UUID> repositoryIds) {
        Map<UUID, String> repositoryNames = new HashMap<>();
        // The repositories of the organization among the ids, ARCHIVED ones included, read in one query
        for (Repository repository : repositoryQueryService.getEntitiesByIds(organizationId, repositoryIds)) {
            repositoryNames.put(repository.getId(), repository.getName());
        }
        return repositoryNames;
    }

    private Map<UUID, List<SessionLinkResponse>> buildLinksOnEachSession(List<Session> sessions,
            List<SessionLink> links) {
        Map<UUID, List<SessionLinkResponse>> linksOnEachSession = new HashMap<>();
        // Every session of the page gets its list of links, an empty one while it has none
        for (Session session : sessions) {
            linksOnEachSession.put(session.getId(), new ArrayList<>());
        }
        // Each link joins the list of its session, keeping the order the caller read them in
        for (SessionLink link : links) {
            List<SessionLinkResponse> sessionLinks = linksOnEachSession.get(link.getSession().getId());
            // A link of a session that is not on the page has no tile to show it
            if (sessionLinks != null) {
                sessionLinks.add(toLinkResponse(link));
            }
        }
        return linksOnEachSession;
    }

    private Integer findReleaseNumber(Session session) {
        // A session that has not shipped in a release names none
        if (session.getReleaseId() == null) {
            return null;
        }
        return releaseQueryService.getEntityById(session.getOrganizationId(), session.getReleaseId()).getNumber();
    }

    private List<SessionListResponse> buildListRows(List<Session> sessions, Map<UUID, String> repositoryNames,
            Map<UUID, String> userNames, Map<UUID, UserKind> userKinds, Map<UUID, String> machineNames,
            Map<UUID, UUID> accountOfEachSession, Map<UUID, List<SessionLinkResponse>> linksOnEachSession,
            Set<String> waitingSessionIds) {
        List<SessionListResponse> rows = new ArrayList<>();
        // One tile per session, with the names, links and states read for the page
        for (Session session : sessions) {
            String repositoryName = null;
            // A session outside a known repository names none; a map read for the page may refuse a null key
            if (session.getRepositoryId() != null) {
                repositoryName = repositoryNames.get(session.getRepositoryId());
            }
            String identityConflictUserDisplayName = null;
            UserKind identityConflictUserKind = null;
            // Only a session whose git email another user holds names that user; a map read for the page may
            // refuse a null key
            if (session.getIdentityConflictUserId() != null) {
                identityConflictUserDisplayName = userNames.get(session.getIdentityConflictUserId());
                identityConflictUserKind = userKinds.get(session.getIdentityConflictUserId());
            }
            // The features are copied out of the session row, so the response no longer refers to the entity
            List<String> features = new ArrayList<>(session.getFeatures());
            rows.add(SessionListResponse.builder()
                    .id(session.getId())
                    .sessionId(session.getSessionId())
                    .title(session.getTitle())
                    .repositoryId(session.getRepositoryId())
                    .repositoryName(repositoryName)
                    .userId(session.getUserId())
                    .userDisplayName(userNames.get(session.getUserId()))
                    .userKind(userKinds.get(session.getUserId()))
                    .machineId(session.getMachineId())
                    .machineName(machineNames.get(session.getMachineId()))
                    .identityConflictUserId(session.getIdentityConflictUserId())
                    .identityConflictUserDisplayName(identityConflictUserDisplayName)
                    .identityConflictUserKind(identityConflictUserKind)
                    .branch(session.getBranch())
                    .model(session.getModel())
                    .claudeCodeVersion(session.getClaudeCodeVersion())
                    .accountEmail(session.getAccountEmail())
                    .accountOrganizationUuid(session.getAccountOrganizationUuid())
                    .accountId(accountOfEachSession.get(session.getId()))
                    .accountOrganizationName(session.getAccountOrganizationName())
                    .billingType(session.getBillingType())
                    .seatTier(session.getSeatTier())
                    .startedAt(session.getStartedAt())
                    .lastEventAt(session.getLastEventAt())
                    .ended(session.isEnded())
                    .waiting(waitingSessionIds.contains(session.getSessionId()))
                    .eventCount(session.getEventCount())
                    .features(features)
                    .links(linksOnEachSession.get(session.getId()))
                    .createdAt(session.getCreatedAt())
                    .build());
        }
        return rows;
    }

    private String selectName(UUID id, Map<UUID, String> names) {
        // A session without such a repository or user names none; the map read for the page may refuse a null key
        if (id == null) {
            return null;
        }
        return names.get(id);
    }

    private UserKind selectKind(UUID userId, Map<UUID, UserKind> userKinds) {
        // A session without such a user, such as one without an identity conflict, names no kind
        if (userId == null) {
            return null;
        }
        return userKinds.get(userId);
    }

    private List<SessionLinkResponse> buildLinkResponses(List<SessionLink> links) {
        List<SessionLinkResponse> linkResponses = new ArrayList<>();
        for (SessionLink link : links) {
            linkResponses.add(toLinkResponse(link));
        }
        return linkResponses;
    }

    private List<SessionSubagentResponse> buildSubagentResponses(List<SessionSubagent> subagents) {
        List<SessionSubagentResponse> subagentResponses = new ArrayList<>();
        for (SessionSubagent subagent : subagents) {
            subagentResponses.add(SessionSubagentResponse.builder()
                    .agentId(subagent.getAgentId())
                    .subagentType(subagent.getSubagentType())
                    .model(subagent.getModel())
                    .description(subagent.getDescription())
                    .startedAt(subagent.getStartedAt())
                    .endedAt(subagent.getEndedAt())
                    .build());
        }
        return subagentResponses;
    }

    private List<SessionSkillUseResponse> buildSkillUseResponses(List<SessionSkillUse> skillUses) {
        List<SessionSkillUseResponse> skillUseResponses = new ArrayList<>();
        for (SessionSkillUse skillUse : skillUses) {
            skillUseResponses.add(SessionSkillUseResponse.builder()
                    .skill(skillUse.getSkill())
                    .source(skillUse.getSource())
                    .useCount(skillUse.getUseCount())
                    .firstUsedAt(skillUse.getFirstUsedAt())
                    .build());
        }
        return skillUseResponses;
    }

    /** The status of a handoff file is the one its text declares, read by {@link HandoffStatusParser}. */
    private List<SessionHandoffSummaryResponse> buildHandoffSummaries(List<SessionHandoffSnapshot> snapshots) {
        List<SessionHandoffSummaryResponse> summaries = new ArrayList<>();
        for (SessionHandoffSnapshot snapshot : snapshots) {
            summaries.add(SessionHandoffSummaryResponse.builder()
                    .path(snapshot.getPath())
                    .status(HandoffStatusParser.statusOf(snapshot.getContent()))
                    .capturedAt(snapshot.getCapturedAt())
                    .build());
        }
        return summaries;
    }

    /** The status of a handoff file is the one its text declares, read by {@link HandoffStatusParser}. */
    private List<SessionHandoffResponse> buildHandoffResponses(List<SessionHandoffSnapshot> snapshots) {
        List<SessionHandoffResponse> handoffs = new ArrayList<>();
        for (SessionHandoffSnapshot snapshot : snapshots) {
            handoffs.add(SessionHandoffResponse.builder()
                    .path(snapshot.getPath())
                    .status(HandoffStatusParser.statusOf(snapshot.getContent()))
                    .content(snapshot.getContent())
                    .capturedAt(snapshot.getCapturedAt())
                    .build());
        }
        return handoffs;
    }

    private List<SessionFilterUserResponse> buildFilterUsers(List<UUID> userIds, Map<UUID, String> userNames) {
        List<SessionFilterUserResponse> users = new ArrayList<>();
        // One option per user, by name; a user no longer found keeps their place without a name
        for (UUID userId : userIds) {
            users.add(SessionFilterUserResponse.builder()
                    .id(userId)
                    .displayName(userNames.get(userId))
                    .build());
        }
        // By name, unknown names last, then by id
        users.sort(USERS_BY_NAME_THEN_ID);
        return users;
    }

    private List<SessionFilterMachineResponse> buildFilterMachines(List<SessionMachineUserProjection> machineUsers,
            Map<UUID, String> machineNames) {
        List<SessionFilterMachineResponse> machines = new ArrayList<>();
        Set<UUID> machinesOffered = new HashSet<>();
        // A machine belongs to one user, so each machine is offered once; should a session ever disagree, the user
        // of the first row is kept
        for (SessionMachineUserProjection machineUser : machineUsers) {
            if (!machinesOffered.contains(machineUser.getMachineId())) {
                machinesOffered.add(machineUser.getMachineId());
                machines.add(SessionFilterMachineResponse.builder()
                        .id(machineUser.getMachineId())
                        .machineName(machineNames.get(machineUser.getMachineId()))
                        .userId(machineUser.getUserId())
                        .build());
            }
        }
        // By machine name, unknown names last, then by id
        machines.sort(MACHINES_BY_NAME_THEN_ID);
        return machines;
    }

    private List<SessionFilterSubscriptionResponse> buildFilterSubscriptions(
            List<SessionSubscriptionProjection> projections) {
        List<SessionFilterSubscriptionResponse> subscriptions = new ArrayList<>();
        for (SessionSubscriptionProjection projection : projections) {
            subscriptions.add(SessionFilterSubscriptionResponse.builder()
                    .uuid(projection.getUuid())
                    .name(projection.getName())
                    .billingType(projection.getBillingType())
                    .seatTier(projection.getSeatTier())
                    .build());
        }
        return subscriptions;
    }

    /**
     * The recorder keeps seq, at, event and agent_id in their own columns; they go back into the
     * payload. A main-session event has no agent id, so the key stays out.
     */
    private List<Map<String, Object>> buildEventResponses(List<SessionEvent> events) {
        List<Map<String, Object>> eventResponses = new ArrayList<>();
        for (SessionEvent event : events) {
            Map<String, Object> eventResponse = new HashMap<>(event.getPayload());
            eventResponse.put(SessionConstant.EVENT_SEQ, event.getSeq());
            eventResponse.put(SessionConstant.EVENT_AT, event.getAt().toString());
            eventResponse.put(SessionConstant.EVENT_NAME, event.getEvent());
            if (event.getAgentId() != null) {
                eventResponse.put(SessionConstant.EVENT_AGENT_ID, event.getAgentId());
            }
            eventResponses.add(eventResponse);
        }
        return eventResponses;
    }
}
