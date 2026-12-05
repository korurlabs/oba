package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;

/**
 * Reads the names of the agents of runs, which the runs show. Kaya shows the organization's agent list to an
 * ADMIN or OWNER only, so every run carries its own agent's name rather than leaving a reader to look the agent
 * up. The name is the one Kaya shows for every user, read through {@link KayaUserQueryService#getDisplayNames}.
 *
 * The agents of several runs are read at once, however many runs one response holds. A deleted agent is not
 * found, so its runs show no name.
 */
@Component
@RequiredArgsConstructor
public class RunAgentReader {

    private final KayaUserQueryService kayaUserQueryService;

    /**
     * The name of the agent of one run.
     *
     * @param run the run
     * @return the agent's display name, or null when the agent was deleted
     */
    public String agentNameOf(AgentRun run) {
        return agentNamesOf(run.getOrganizationId(), List.of(run)).get(run.getAgentUserId());
    }

    /**
     * The names of the agents of several runs of one organization, read at once.
     *
     * @param organizationId the organization of the runs
     * @param runs           the runs
     * @return the display name per agent user id; a deleted agent has no entry
     */
    public Map<UUID, String> agentNamesOf(UUID organizationId, Collection<AgentRun> runs) {
        List<UUID> agentUserIds = runs.stream()
                .map(AgentRun::getAgentUserId)
                .distinct()
                .toList();
        return kayaUserQueryService.getDisplayNames(organizationId, agentUserIds);
    }
}
