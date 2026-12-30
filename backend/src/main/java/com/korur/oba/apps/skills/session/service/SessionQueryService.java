package com.korur.oba.apps.skills.session.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.skills.session.dto.request.SessionQueryRequest;
import com.korur.oba.apps.skills.session.dto.response.SessionDetailResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionFiltersResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.skills.session.dto.response.SessionListResponse;
import com.korur.oba.apps.skills.session.entity.Session;

/**
 * Reads the sessions of an organization for the wall and the session view. A session of another
 * organization answers the same 404 as an unknown session id. A session's history holds its user's
 * prompts and code, so an OWNER or ADMIN reads every session and anyone below ADMIN only their own and
 * those of the agents they own now; {@link #getReader} decides it, and every method that takes a User
 * applies it. A session the caller may not read answers the same 404 as an unknown one.
 * <p>
 * The methods without a User or a reader apply no reader rule. They serve system callers (ingest,
 * agent run linking, plan ingest) and other domains that redact by a reader themselves; their result
 * must never reach a member's response unchecked.
 */
public interface SessionQueryService {

    /**
     * Decides whose sessions the caller may read in the organization: every session for an OWNER or
     * ADMIN, otherwise the caller's own and those of the agents the caller owns now.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @return the reader; its userIds always hold the caller's id
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException when the user has no
     *         access to the organization
     */
    SessionReaderInternal getReader(User user, UUID organizationId);

    /**
     * Lists the sessions of the organization the caller may read, newest last event first. A user
     * filter naming someone the caller may not read gives an empty page.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param request        paging (60 by default) and filters
     * @return one page of readable sessions with their names and links
     */
    Page<SessionListResponse> listSessions(User user, UUID organizationId, SessionQueryRequest request);

    /**
     * The options of the wall's user, machine, model and subscription filters: the values the
     * sessions the caller may read hold.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @return the options, each list ordered for display
     */
    SessionFiltersResponse getFilters(User user, UUID organizationId);

    /**
     * Reads one session with its subagents, skills used, handoff list and links.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param sessionId      the Claude Code session id
     * @return the session
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such session or the caller may not read it
     */
    SessionDetailResponse getSession(User user, UUID organizationId, String sessionId);

    /**
     * The events of a session in seq order, each as the recorder wrote it.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param sessionId      the Claude Code session id
     * @param afterSeq       only events with a higher seq; 0 for all
     * @return the events
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such session or the caller may not read it
     */
    List<Map<String, Object>> getEvents(User user, UUID organizationId, String sessionId, long afterSeq);

    /**
     * The handoff snapshots of a session the caller may read, with their content, by path.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param sessionId      the Claude Code session id
     * @return the snapshots
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such session or the caller may not read it
     */
    List<SessionHandoffResponse> getHandoffs(User user, UUID organizationId, String sessionId);

    /**
     * The handoff snapshots of a session with their content, by path. Applies no reader rule: for a
     * system caller such as plan ingest, never for a member's response.
     *
     * @param organizationId the organization of the request
     * @param sessionId      the Claude Code session id
     * @return the snapshots
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no session of that session
     */
    List<SessionHandoffResponse> getHandoffs(UUID organizationId, String sessionId);

    /**
     * Resolves a session the caller may read within the organization, for an action a member takes on
     * one session (reading it, linking, deleting).
     *
     * @param user           the signed-in user
     * @param organizationId the organization the session must belong to
     * @param sessionId      the Claude Code session id
     * @return the session
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001, with the same
     *         body as for an unknown id, when the organization has no such session or the caller may
     *         not read it
     */
    Session getReadableEntityBySessionId(User user, UUID organizationId, String sessionId);

    /**
     * Resolves a session within the organization. Applies no reader rule; a member's action uses
     * {@link #getReadableEntityBySessionId}.
     *
     * @param organizationId the organization the session must belong to
     * @param sessionId      the Claude Code session id
     * @return the session
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 otherwise
     */
    Session getEntityBySessionId(UUID organizationId, String sessionId);

    /**
     * Finds a session within the organization, for a caller that keeps a Claude Code session id as
     * plain text and for which an unknown session is an ordinary answer. Throwing out of this
     * transactional service would mark the caller's transaction for rollback.
     * Applies no reader rule: a caller that shows the result to a member checks {@link #getReader} first.
     *
     * @param organizationId the organization the session must belong to
     * @param sessionId      the Claude Code session id
     * @return the session, or empty when the organization has none of that id
     */
    Optional<Session> findEntityBySessionId(UUID organizationId, String sessionId);

    /**
     * Finds sessions of the organization by their Claude Code session ids, for another domain that
     * keeps those ids as plain text and shows a whole page of rows at once.
     * Applies no reader rule: a caller that shows the result to a member checks {@link #getReader} first.
     *
     * @param organizationId the organization the sessions must belong to
     * @param sessionIds     the Claude Code session ids, none of them null; may be empty
     * @return the session per Claude Code session id; an id of another organization or an unknown
     *         id has no entry
     */
    Map<String, Session> findEntitiesBySessionIds(UUID organizationId, Collection<String> sessionIds);

    /**
     * Finds the sessions that Claude Code sessions on the web recorded, for another domain that keeps the
     * id of a session on the web and the user that ran it. Only a session of the named user matches: the
     * recorder reports the id as free text, so a session of another user that names the same id is never
     * taken for it.
     * Applies no reader rule: a caller that shows the result to a member checks {@link #getReader} first.
     *
     * @param organizationId   the organization the sessions must belong to
     * @param userIds          the users that ran the sessions on the web; may be empty
     * @param remoteSessionIds the ids of the sessions on the web, none of them null; may be empty
     * @return at most one session per user and id of a session on the web, the earliest started one, by its
     *         Claude Code session id; a pair Skills has no recording of has no row
     */
    List<SessionRemoteLinkProjection> findRemoteLinks(UUID organizationId, Collection<UUID> userIds,
            Collection<String> remoteSessionIds);

    /**
     * Finds the session on the web that one session recorded, for another domain that keeps the id of a
     * session on the web: the reverse of {@link #findRemoteLinks}, read from the same first SessionStart event.
     * Applies no reader rule: a caller that shows the result to a member checks {@link #getReader} first.
     *
     * @param organizationId the organization the session must belong to
     * @param sessionId      the Claude Code session id
     * @return the session with its user and the id of its session on the web; empty when the session did not
     *         run on the web or the organization has no such session
     */
    Optional<SessionRemoteLinkProjection> findRemoteLink(UUID organizationId, String sessionId);

    /**
     * Finds which sessions wait for their user, by the rule of the waiting banner on the session page: the
     * main session finished its turn (a Stop without a subagent) and no prompt or tool call of the main
     * session followed, and the session has not ended.
     * Applies no reader rule: a caller that shows the result to a member checks {@link #getReader} first.
     *
     * @param organizationId the organization the sessions must belong to
     * @param sessionIds     the Claude Code session ids, none of them null; may be empty
     * @return the Claude Code session ids of the sessions that wait; an id of another organization or an
     *         unknown id is never in it
     */
    Set<String> findWaitingSessionIds(UUID organizationId, Collection<String> sessionIds);

    /**
     * The handoffs of a feature across the sessions of a repository: the newest snapshot of each
     * path below handoffs/{feature}/, whichever session captured it, so the plan page shows the
     * progress of every implementation unit of the feature.
     * Only snapshots of sessions the reader may read count, so for a member below ADMIN the newest
     * snapshot a readable session captured stands for a path, and a path only other members' sessions
     * wrote is left out.
     *
     * @param reader         whose sessions the caller may read, from {@link #getReader}
     * @param organizationId the organization of the repository
     * @param repositoryId   the repository whose sessions are read
     * @param feature        the feature directory below handoffs/
     * @return the newest readable snapshot per path, ordered by path; empty when no readable session wrote one
     */
    List<SessionHandoffResponse> findFeatureHandoffs(SessionReaderInternal reader, UUID organizationId, UUID repositoryId,
            String feature);

    /**
     * Resolves sessions of the organization by their row ids, for another domain that keeps
     * plain session row ids and shows the sessions' Claude Code ids and titles.
     * Applies no reader rule: a caller that shows the result to a member checks {@link #getReader} first.
     *
     * @param organizationId the organization the sessions must belong to
     * @param ids            the session row ids; may be empty
     * @return the session per row id; an id of another organization or an unknown id has no entry
     */
    Map<UUID, Session> findEntitiesByIds(UUID organizationId, Collection<UUID> ids);
}
