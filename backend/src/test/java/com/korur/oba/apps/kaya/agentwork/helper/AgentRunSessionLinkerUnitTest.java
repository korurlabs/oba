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
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A run is linked to the Kaya session its own agent recorded under the id of the run's session on the web,
 * and to no other user's session.
 */
@ExtendWith(MockitoExtension.class)
class AgentRunSessionLinkerUnitTest {

    private static final String REMOTE_SESSION_ID = "session_01AbCdEf";
    private static final String KAYA_SESSION_ID = "3f1c2a9e-1b7d-4c55-9f0a-2d7e8c1b4a60";

    @Mock
    private SessionQueryService sessionQueryService;

    private AgentRunSessionLinker linker;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        linker = new AgentRunSessionLinker(sessionQueryService);
    }

    private AgentRun run(UUID agentUserId, String sessionId) {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .agentUserId(agentUserId)
                .sessionId(sessionId)
                .build();
    }

    private static SessionRemoteLinkProjection link(UUID userId, String remoteSessionId, String sessionId) {
        return new SessionRemoteLinkProjection() {
            @Override
            public String getSessionId() {
                return sessionId;
            }

            @Override
            public UUID getUserId() {
                return userId;
            }

            @Override
            public String getRemoteSessionId() {
                return remoteSessionId;
            }
        };
    }

    @Test
    void kayaSessionIdOf_sessionOfTheRunsAgent_returnsItsClaudeCodeSessionId() {
        AgentRun run = run(agentId, REMOTE_SESSION_ID);
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId), Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of(link(agentId, REMOTE_SESSION_ID, KAYA_SESSION_ID)));

        String result = linker.kayaSessionIdOf(run);

        assertThat(result).isEqualTo(KAYA_SESSION_ID);
    }

    @Test
    void kayaSessionIdOf_noRecordingYet_returnsNull() {
        AgentRun run = run(agentId, REMOTE_SESSION_ID);
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId), Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of());

        String result = linker.kayaSessionIdOf(run);

        assertThat(result).isNull();
    }

    // A run that has not started has no session on the web, so Kaya is not asked.
    @Test
    void kayaSessionIdOf_runWithoutSession_returnsNullWithoutAQuery() {
        AgentRun run = run(agentId, null);

        String result = linker.kayaSessionIdOf(run);

        assertThat(result).isNull();
        verify(sessionQueryService, never()).findRemoteLinks(any(), any(), any());
    }

    // Two agents of one organization may both have recorded a session that names the same id; each run
    // gets the session of its own agent, so one agent's run never opens another's session.
    @Test
    void kayaSessionIdsOf_sameRemoteIdForTwoAgents_linksEachRunToItsOwnAgentsSession() {
        UUID otherAgentId = UUID.randomUUID();
        AgentRun ownRun = run(agentId, REMOTE_SESSION_ID);
        AgentRun otherRun = run(otherAgentId, REMOTE_SESSION_ID);
        AgentRun notStarted = run(agentId, null);
        String otherKayaSessionId = "9b8a7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d";
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId, otherAgentId),
                Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of(link(agentId, REMOTE_SESSION_ID, KAYA_SESSION_ID),
                        link(otherAgentId, REMOTE_SESSION_ID, otherKayaSessionId)));

        Map<UUID, String> result = linker.kayaSessionIdsOf(organizationId, List.of(ownRun, otherRun, notStarted));

        assertThat(result)
                .containsExactlyInAnyOrderEntriesOf(Map.of(ownRun.getId(), KAYA_SESSION_ID,
                        otherRun.getId(), otherKayaSessionId));
    }

    // Only the agent's sessions are read, so another user's session naming the run's id is never offered;
    // a row of another user is ignored all the same.
    @Test
    void kayaSessionIdsOf_sessionOfAnotherUser_isNotLinked() {
        AgentRun run = run(agentId, REMOTE_SESSION_ID);
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId), Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of(link(UUID.randomUUID(), REMOTE_SESSION_ID, KAYA_SESSION_ID)));

        Map<UUID, String> result = linker.kayaSessionIdsOf(organizationId, List.of(run));

        assertThat(result).isEmpty();
    }
}
