package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Reads the agents of runs, whose names the runs show. Kaya shows the organization's agent list to an ADMIN or
 * OWNER only, so every run carries its own agent's name rather than leaving a reader to look the agent up.
 *
 * The agents of several runs are read at once, however many runs one response holds. A deleted agent is not
 * found, so its runs show no name.
 */
@Component
@RequiredArgsConstructor
public class RunAgentReader {

    private final UserQueryService userQueryService;

    /**
     * The agent of one run.
     *
     * @param run the run
     * @return the agent user, or null when the agent was deleted
     */
    public User agentOf(AgentRun run) {
        return agentsOf(List.of(run)).get(run.getAgentUserId());
    }

    /**
     * The agents of several runs, read at once.
     *
     * @param runs the runs
     * @return the agent user per user id; a deleted agent has no entry
     */
    public Map<UUID, User> agentsOf(Collection<AgentRun> runs) {
        List<UUID> agentUserIds = runs.stream()
                .map(AgentRun::getAgentUserId)
                .distinct()
                .toList();
        if (agentUserIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, User> agentsById = new HashMap<>();
        for (User agent : userQueryService.getUserEntitiesByIds(agentUserIds)) {
            agentsById.put(agent.getId(), agent);
        }
        return agentsById;
    }
}
