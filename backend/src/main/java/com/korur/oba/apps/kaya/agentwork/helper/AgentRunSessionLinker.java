package com.korur.oba.apps.kaya.agentwork.helper;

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
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;

/**
 * Finds the Kaya session that recorded an agent run's session on the web.
 *
 * A run keeps the id its session on the web reported at the start; the recorder in that session reports
 * the same id with the session's first event. The run's agent is the user of the machine that both started
 * the run and recorded the session, so only a session of the run's own agent is taken: another user's
 * session that names the same id is never linked to the run. A run that has not started, or whose session
 * Kaya has not received yet, has no link.
 */
@Component
@RequiredArgsConstructor
public class AgentRunSessionLinker {

    private final SessionQueryService sessionQueryService;

    /**
     * The Kaya session of one run.
     *
     * @param run the run
     * @return the Kaya session's Claude Code session id, or null when the run has no session on the web or
     *         Kaya no recording of it
     */
    public String kayaSessionIdOf(AgentRun run) {
        return kayaSessionIdsOf(run.getOrganizationId(), List.of(run)).get(run.getId());
    }

    /**
     * The Kaya sessions of several runs of one organization, read at once.
     *
     * @param organizationId the organization of the runs
     * @param runs           the runs
     * @return the Kaya session's Claude Code session id per run id; a run without a linked session has no
     *         entry
     */
    public Map<UUID, String> kayaSessionIdsOf(UUID organizationId, Collection<AgentRun> runs) {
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
            String kayaSessionId = run.getSessionId() == null ? null
                    : sessionsByUser.getOrDefault(run.getAgentUserId(), Map.of()).get(run.getSessionId());
            if (kayaSessionId != null) {
                linked.put(run.getId(), kayaSessionId);
            }
        }
        return linked;
    }
}
