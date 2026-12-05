package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The agent names of a response's runs are read through Kaya's own user query in one lookup, however many
 * runs it holds, and a deleted agent is simply not found.
 */
@ExtendWith(MockitoExtension.class)
class RunAgentReaderUnitTest {

    @Mock
    private KayaUserQueryService kayaUserQueryService;

    private RunAgentReader reader;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID otherAgentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        reader = new RunAgentReader(kayaUserQueryService);
    }

    private AgentRun run(UUID agentUserId) {
        return AgentRun.builder().id(UUID.randomUUID()).organizationId(organizationId).agentUserId(agentUserId)
                .build();
    }

    /**
     * Three runs of two agents get both agents' names from one display name lookup that names each agent once.
     */
    @Test
    void agentNamesOf_runsOfTwoAgents_readsEachAgentOnceInOneLookup() {
        when(kayaUserQueryService.getDisplayNames(organizationId, List.of(agentId, otherAgentId)))
                .thenReturn(Map.of(agentId, "Builder", otherAgentId, "Reviewer"));

        Map<UUID, String> names = reader.agentNamesOf(organizationId,
                List.of(run(agentId), run(otherAgentId), run(agentId)));

        assertThat(names).containsExactlyInAnyOrderEntriesOf(Map.of(agentId, "Builder", otherAgentId, "Reviewer"));
        verify(kayaUserQueryService, times(1)).getDisplayNames(any(), anyCollection());
    }

    /**
     * An agent the display name lookup does not return, as for a deleted agent, has no entry.
     */
    @Test
    void agentNamesOf_deletedAgent_hasNoEntry() {
        when(kayaUserQueryService.getDisplayNames(organizationId, List.of(agentId, otherAgentId)))
                .thenReturn(Map.of(agentId, "Builder"));

        Map<UUID, String> names = reader.agentNamesOf(organizationId, List.of(run(agentId), run(otherAgentId)));

        assertThat(names).containsOnlyKeys(agentId);
    }

    /**
     * The name of one run's agent is read in the run's organization.
     */
    @Test
    void agentNameOf_run_returnsItsAgentsNameReadInTheRunsOrganization() {
        when(kayaUserQueryService.getDisplayNames(organizationId, List.of(agentId)))
                .thenReturn(Map.of(agentId, "Builder"));

        assertThat(reader.agentNameOf(run(agentId))).isEqualTo("Builder");
    }

    /**
     * A run whose agent the display name lookup does not return, as for a deleted agent, gets a null name.
     */
    @Test
    void agentNameOf_deletedAgent_returnsNull() {
        when(kayaUserQueryService.getDisplayNames(organizationId, List.of(agentId))).thenReturn(Map.of());

        assertThat(reader.agentNameOf(run(agentId))).isNull();
    }
}
