package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.skills.session.service.SessionQueryService;

/**
 * Finds the Skills session that recorded an agent run's session on the web.
 *
 * A run keeps the id its session on the web reported at the start; the recorder in that session reports
 * the same id with the session's first event. The run's agent is the user of the machine that both started
 * the run and recorded the session, so only a session of the run's own agent is taken: another user's
 * session that names the same id is never linked to the run. A run that has not started, or whose session
 * Skills has not received yet, has no link.
 *
 * A linked run waits while it is RUNNING and its session waits for its user, by the rule of the waiting
 * banner on the session page. Only a running run can wait: the session of a run that ended stays idle
 * for good, and nobody is expected to answer it.
 */
@Component
@RequiredArgsConstructor
public class AgentRunSessionLinker {

    private final SessionQueryService sessionQueryService;

    /**
     * The Skills session of one run.
     *
     * @param run the run
     * @return the Skills session and whether the run waits there, or null when the run has no session on the
     *         web or Skills no recording of it
     */
    public AgentRunSession sessionOf(AgentRun run) {
        return sessionsOf(run.getOrganizationId(), List.of(run)).get(run.getId());
    }

    /**
     * The Skills sessions of several runs of one organization, and which of the runs wait, read at once.
     *
     * @param organizationId the organization of the runs
     * @param runs           the runs
     * @return the Skills session per run id; a run without a linked session has no entry
     */
    public Map<UUID, AgentRunSession> sessionsOf(UUID organizationId, Collection<AgentRun> runs) {
        Map<UUID, String> skillsSessionIds = skillsSessionIdsOf(organizationId, runs);
        if (skillsSessionIds.isEmpty()) {
            return Map.of();
        }
        Set<UUID> runningRunIds = new HashSet<>();
        Set<String> runningSessionIds = new HashSet<>();
        for (AgentRun run : runs) {
            String skillsSessionId = skillsSessionIds.get(run.getId());
            if (skillsSessionId != null && run.getState() == AgentRunState.RUNNING) {
                runningRunIds.add(run.getId());
                runningSessionIds.add(skillsSessionId);
            }
        }
        Set<String> waitingSessionIds = sessionQueryService.findWaitingSessionIds(organizationId, runningSessionIds);
        Map<UUID, AgentRunSession> sessions = new HashMap<>();
        for (Map.Entry<UUID, String> linked : skillsSessionIds.entrySet()) {
            boolean waiting = runningRunIds.contains(linked.getKey()) && waitingSessionIds.contains(linked.getValue());
            sessions.put(linked.getKey(), new AgentRunSession(linked.getValue(), waiting));
        }
        return sessions;
    }

    /**
     * The Skills sessions of several runs of one organization, read at once.
     *
     * @param organizationId the organization of the runs
     * @param runs           the runs
     * @return the Skills session's Claude Code session id per run id; a run without a linked session has no
     *         entry
     */
    public Map<UUID, String> skillsSessionIdsOf(UUID organizationId, Collection<AgentRun> runs) {
        Set<UUID> agentUserIds = new HashSet<>();
        Set<String> remoteSessionIds = new HashSet<>();
        for (AgentRun run : runs) {
            if (run.getSessionId() != null) {
                agentUserIds.add(run.getAgentUserId());
                remoteSessionIds.add(run.getSessionId());
            }
        }
        if (remoteSessionIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Map<String, String>> sessionsByUser = new HashMap<>();
        for (SessionRemoteLinkProjection link
                : sessionQueryService.findRemoteLinks(organizationId, agentUserIds, remoteSessionIds)) {
            sessionsByUser.computeIfAbsent(link.getUserId(), (UUID userId) -> new HashMap<>())
                    .put(link.getRemoteSessionId(), link.getSessionId());
        }
        Map<UUID, String> linked = new HashMap<>();
        for (AgentRun run : runs) {
            String skillsSessionId = run.getSessionId() == null ? null
                    : sessionsByUser.getOrDefault(run.getAgentUserId(), Map.of()).get(run.getSessionId());
            if (skillsSessionId != null) {
                linked.put(run.getId(), skillsSessionId);
            }
        }
        return linked;
    }
}
