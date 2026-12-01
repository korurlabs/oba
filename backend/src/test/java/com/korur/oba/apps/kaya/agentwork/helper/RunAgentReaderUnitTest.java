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
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The agents of a response's runs are read in one lookup, however many runs it holds, and a deleted agent
 * is simply not found.
 */
@ExtendWith(MockitoExtension.class)
class RunAgentReaderUnitTest {

    @Mock
    private UserQueryService userQueryService;

    private RunAgentReader reader;

    private final UUID agentId = UUID.randomUUID();
    private final UUID otherAgentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        reader = new RunAgentReader(userQueryService);
    }

    private static AgentRun run(UUID agentUserId) {
        return AgentRun.builder().id(UUID.randomUUID()).agentUserId(agentUserId).build();
    }

    private static User agent(UUID id) {
        return User.builder().id(id).kind(UserKind.AGENT).build();
    }

    @Test
    void agentsOf_runsOfTwoAgents_readsEachAgentOnceInOneLookup() {
        User agent = agent(agentId);
        User otherAgent = agent(otherAgentId);
        when(userQueryService.getUserEntitiesByIds(List.of(agentId, otherAgentId)))
                .thenReturn(List.of(otherAgent, agent));

        Map<UUID, User> agents = reader.agentsOf(List.of(run(agentId), run(otherAgentId), run(agentId)));

        assertThat(agents).containsExactlyInAnyOrderEntriesOf(Map.of(agentId, agent, otherAgentId, otherAgent));
        verify(userQueryService, times(1)).getUserEntitiesByIds(any());
    }

    @Test
    void agentsOf_deletedAgent_hasNoEntry() {
        User agent = agent(agentId);
        when(userQueryService.getUserEntitiesByIds(List.of(agentId, otherAgentId))).thenReturn(List.of(agent));

        Map<UUID, User> agents = reader.agentsOf(List.of(run(agentId), run(otherAgentId)));

        assertThat(agents).containsOnlyKeys(agentId);
    }

    @Test
    void agentsOf_noRuns_readsNothing() {
        assertThat(reader.agentsOf(List.of())).isEmpty();

        verify(userQueryService, never()).getUserEntitiesByIds(any());
    }

    @Test
    void agentOf_run_returnsItsAgent() {
        User agent = agent(agentId);
        when(userQueryService.getUserEntitiesByIds(List.of(agentId))).thenReturn(List.of(agent));

        assertThat(reader.agentOf(run(agentId))).isSameAs(agent);
    }

    @Test
    void agentOf_deletedAgent_returnsNull() {
        when(userQueryService.getUserEntitiesByIds(List.of(agentId))).thenReturn(List.of());

        assertThat(reader.agentOf(run(agentId))).isNull();
    }
}
