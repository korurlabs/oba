package com.korur.oba.apps.skills.session.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.session.dto.projection.SessionCountProjection;
import com.korur.oba.apps.skills.session.dto.projection.SessionMachineUserProjection;
import com.korur.oba.apps.skills.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.skills.session.dto.projection.SessionSubscriptionProjection;
import com.korur.oba.apps.skills.session.entity.Session;

@Repository
public interface SessionRepository extends JpaRepository<Session, UUID>, JpaSpecificationExecutor<Session> {

    /**
     * Creates the session row of a session unless the organization already has one. A unique
     * violation would abort the whole ingest transaction, so a concurrent first batch of the same
     * session is absorbed by the conflict clause instead. features is written as an empty array
     * explicitly so the row never depends on the column default for the entity's list.
     *
     * @return 1 when the row was created, 0 when it already existed
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO skills.sessions (organization_id, repository_id, user_id, machine_id, session_id, title,
                                    started_at, last_event_at, features)
            VALUES (:organizationId, :repositoryId, :userId, :machineId, :sessionId, '', :startedAt, :startedAt,
                    CAST('[]' AS jsonb))
            ON CONFLICT (organization_id, session_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("organizationId") UUID organizationId, @Param("repositoryId") UUID repositoryId,
            @Param("userId") UUID userId, @Param("machineId") UUID machineId, @Param("sessionId") String sessionId,
            @Param("startedAt") Instant startedAt);

    /**
     * Loads the session row of a Claude Code session with a row lock held until the transaction ends, so two
     * batches of one session apply one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Session c WHERE c.organizationId = :organizationId AND c.sessionId = :sessionId")
    Optional<Session> findByOrganizationIdAndSessionIdForUpdate(@Param("organizationId") UUID organizationId,
            @Param("sessionId") String sessionId);


    Optional<Session> findByOrganizationIdAndSessionId(UUID organizationId, String sessionId);

    List<Session> findByOrganizationIdAndSessionIdIn(UUID organizationId, Collection<String> sessionIds);

    /**
     * Finds the sessions of the given users that a Claude Code session on the web recorded under one of
     * the given ids. The recorder writes that id only into the SessionStart event, so each session is
     * matched by its first SessionStart event, which the (session_id, seq) key reaches in a step or two;
     * the other events of a session are never read. One id may have been recorded by more than one session
     * of a user, for example after a /clear on the web, so the earliest started one stands for it.
     *
     * @param organizationId   the organization the sessions belong to
     * @param userIds          the users whose sessions are matched, not empty
     * @param remoteSessionIds the ids of sessions on the web, not empty
     * @return at most one row per user and id of a session on the web
     */
    @Query(value = """
            SELECT DISTINCT ON (c.user_id, e.remote_session_id)
                   c.session_id AS sessionId, c.user_id AS userId, e.remote_session_id AS remoteSessionId
            FROM skills.sessions c
            CROSS JOIN LATERAL (SELECT ev.payload ->> 'remote_session_id' AS remote_session_id
                                FROM skills.session_events ev
                                WHERE ev.session_id = c.id
                                  AND ev.event = 'SessionStart'
                                ORDER BY ev.seq
                                LIMIT 1) e
            WHERE c.organization_id = :organizationId
              AND c.user_id IN (:userIds)
              AND e.remote_session_id IN (:remoteSessionIds)
            ORDER BY c.user_id, e.remote_session_id, c.started_at, c.id
            """, nativeQuery = true)
    List<SessionRemoteLinkProjection> findRemoteLinks(@Param("organizationId") UUID organizationId,
            @Param("userIds") Collection<UUID> userIds,
            @Param("remoteSessionIds") Collection<String> remoteSessionIds);

    /**
     * Finds the id of the session on the web that one session recorded, from its first SessionStart event,
     * the event {@link #findRemoteLinks} matches on.
     *
     * @param organizationId the organization the session belongs to
     * @param sessionId      the Claude Code session id
     * @return the session with its user and the id of its session on the web; empty for a session that did
     *         not run on the web or is unknown
     */
    @Query(value = """
            SELECT c.session_id AS sessionId, c.user_id AS userId, e.remote_session_id AS remoteSessionId
            FROM skills.sessions c
            CROSS JOIN LATERAL (SELECT ev.payload ->> 'remote_session_id' AS remote_session_id
                                FROM skills.session_events ev
                                WHERE ev.session_id = c.id
                                  AND ev.event = 'SessionStart'
                                ORDER BY ev.seq
                                LIMIT 1) e
            WHERE c.organization_id = :organizationId
              AND c.session_id = :sessionId
              AND e.remote_session_id IS NOT NULL
            """, nativeQuery = true)
    Optional<SessionRemoteLinkProjection> findRemoteLink(@Param("organizationId") UUID organizationId,
            @Param("sessionId") String sessionId);

    /**
     * Finds the sessions that wait for their user: the last turn of the main session ended and nobody has
     * answered, and the session did not end. This is the rule of the waiting banner on the session page:
     * a Stop of the main session makes it idle; a prompt, a prompt expansion or a tool call of the main
     * session makes it busy again; a Stop or tool call of a subagent changes nothing. Only events of those
     * kinds are read, newest first, so each session is decided by the first one found.
     *
     * @param organizationId the organization the sessions belong to
     * @param sessionIds     the Claude Code session ids, not empty
     * @return the Claude Code session ids of the sessions that wait
     */
    @Query(value = """
            SELECT c.session_id
            FROM skills.sessions c
            CROSS JOIN LATERAL (SELECT ev.event
                                FROM skills.session_events ev
                                WHERE ev.session_id = c.id
                                  AND (ev.event IN ('UserPromptSubmit', 'UserPromptExpansion')
                                       OR (ev.event IN ('Stop', 'PreToolUse') AND COALESCE(ev.agent_id, '') = ''))
                                ORDER BY ev.seq DESC
                                LIMIT 1) last_turn
            WHERE c.organization_id = :organizationId
              AND c.session_id IN (:sessionIds)
              AND NOT c.ended
              AND last_turn.event = 'Stop'
              AND NOT EXISTS (SELECT 1
                              FROM skills.session_events ended
                              WHERE ended.session_id = c.id
                                AND ended.event = 'SessionEnd')
            """, nativeQuery = true)
    List<String> findWaitingSessionIds(@Param("organizationId") UUID organizationId,
            @Param("sessionIds") Collection<String> sessionIds);

    /**
     * Counts the sessions of each given user and finds the last event of the newest one.
     *
     * @return one row per user with sessions; a user without sessions has none
     */
    @Query(value = """
            SELECT c.user_id AS id, COUNT(*) AS sessions, MAX(c.last_event_at) AS lastEventAt
            FROM skills.sessions c
            WHERE c.organization_id = :organizationId
              AND c.user_id IN (:userIds)
            GROUP BY c.user_id
            """, nativeQuery = true)
    List<SessionCountProjection> countByUserIds(@Param("organizationId") UUID organizationId,
            @Param("userIds") Collection<UUID> userIds);

    /**
     * Counts the sessions of each given machine and finds the last event of the newest one.
     *
     * @return one row per machine with sessions; a machine without sessions has none
     */
    @Query(value = """
            SELECT c.machine_id AS id, COUNT(*) AS sessions, MAX(c.last_event_at) AS lastEventAt
            FROM skills.sessions c
            WHERE c.organization_id = :organizationId
              AND c.machine_id IN (:machineIds)
            GROUP BY c.machine_id
            """, nativeQuery = true)
    List<SessionCountProjection> countByMachineIds(@Param("organizationId") UUID organizationId,
            @Param("machineIds") Collection<UUID> machineIds);

    /**
     * The users of the sessions the reader may read. The four filter option queries take the same two
     * reader values: readsEverySession lifts the limit for an OWNER or ADMIN, otherwise only sessions
     * of readableUserIds count, a list that always holds the caller and so is never empty.
     */
    @Query(value = """
            SELECT DISTINCT c.user_id
            FROM skills.sessions c
            WHERE c.organization_id = :organizationId
              AND (:readsEverySession OR c.user_id IN (:readableUserIds))
            """, nativeQuery = true)
    List<UUID> findDistinctUserIds(@Param("organizationId") UUID organizationId,
            @Param("readsEverySession") boolean readsEverySession,
            @Param("readableUserIds") Collection<UUID> readableUserIds);

    @Query(value = """
            SELECT DISTINCT c.machine_id AS machineId, c.user_id AS userId
            FROM skills.sessions c
            WHERE c.organization_id = :organizationId
              AND (:readsEverySession OR c.user_id IN (:readableUserIds))
            """, nativeQuery = true)
    List<SessionMachineUserProjection> findDistinctMachineUsers(@Param("organizationId") UUID organizationId,
            @Param("readsEverySession") boolean readsEverySession,
            @Param("readableUserIds") Collection<UUID> readableUserIds);

    @Query(value = """
            SELECT DISTINCT c.model
            FROM skills.sessions c
            WHERE c.organization_id = :organizationId
              AND c.model IS NOT NULL
              AND (:readsEverySession OR c.user_id IN (:readableUserIds))
            ORDER BY c.model
            """, nativeQuery = true)
    List<String> findDistinctModels(@Param("organizationId") UUID organizationId,
            @Param("readsEverySession") boolean readsEverySession,
            @Param("readableUserIds") Collection<UUID> readableUserIds);

    /**
     * The Claude organizations the sessions ran on, each with the name, billing type and seat tier
     * of its newest session, since a later seat change shows on new sessions only.
     */
    @Query(value = """
            SELECT s.uuid, s.name, s.billingType, s.seatTier
            FROM (SELECT DISTINCT ON (c.account_organization_uuid)
                         c.account_organization_uuid AS uuid,
                         c.account_organization_name AS name,
                         c.billing_type AS billingType,
                         c.seat_tier AS seatTier
                  FROM skills.sessions c
                  WHERE c.organization_id = :organizationId
                    AND c.account_organization_uuid IS NOT NULL
                    AND (:readsEverySession OR c.user_id IN (:readableUserIds))
                  ORDER BY c.account_organization_uuid, c.last_event_at DESC) s
            ORDER BY s.name NULLS LAST, s.uuid
            """, nativeQuery = true)
    List<SessionSubscriptionProjection> findSubscriptions(@Param("organizationId") UUID organizationId,
            @Param("readsEverySession") boolean readsEverySession,
            @Param("readableUserIds") Collection<UUID> readableUserIds);

    /**
     * Deletes every session whose last event is older than its organization's retention_days in
     * skills.organization_settings, or 180 days, the column's default, for an organization without a
     * row. A session of an AGENT user is kept at least the given agent retention, whatever the
     * organization keeps: those sessions are the only record that tells what an agent did from what
     * a person did, so a short retention must not erase them. The user row outlives its sessions, as
     * the foreign key has no cascade, and a deleted agent keeps its kind, so its sessions keep the
     * floor too. The child rows go with a session by ON DELETE CASCADE; user audit entries do not
     * reference sessions and are never touched. The retention is read in the same statement, so a
     * session is judged by the setting at the moment it is deleted.
     *
     * @param now                the time the retention is measured from
     * @param agentRetentionDays the fewest days a session of an agent is kept after its last event
     * @return the number of sessions deleted
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            DELETE FROM skills.sessions c
            WHERE c.last_event_at < CAST(:now AS timestamptz) - make_interval(days => GREATEST(
                COALESCE(
                    (SELECT s.retention_days FROM skills.organization_settings s WHERE s.organization_id = c.organization_id),
                    180),
                CASE WHEN EXISTS (SELECT 1 FROM shrine.users u WHERE u.id = c.user_id AND u.kind = 'AGENT')
                     THEN :agentRetentionDays ELSE 0 END))
            """, nativeQuery = true)
    int deleteExpired(@Param("now") Instant now, @Param("agentRetentionDays") int agentRetentionDays);
}
