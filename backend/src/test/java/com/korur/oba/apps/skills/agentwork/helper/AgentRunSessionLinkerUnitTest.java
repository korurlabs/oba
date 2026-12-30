package com.korur.oba.apps.skills.agentwork.helper;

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
import com.korur.oba.apps.skills.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.skills.session.service.SessionQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A run is linked to the Skills session its own agent recorded under the id of the run's session on the web,
 * and to no other user's session; it waits only while it is RUNNING and that session waits.
 */
@ExtendWith(MockitoExtension.class)
class AgentRunSessionLinkerUnitTest {

    private static final String REMOTE_SESSION_ID = "session_01AbCdEf";
    private static final String SKILLS_SESSION_ID = "3f1c2a9e-1b7d-4c55-9f0a-2d7e8c1b4a60";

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
        return run(agentUserId, sessionId, AgentRunState.RUNNING);
    }

    private AgentRun run(UUID agentUserId, String sessionId, AgentRunState state) {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .agentUserId(agentUserId)
                .sessionId(sessionId)
                .state(state)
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

    /**
     * A SUCCEEDED run whose agent recorded a session under the run's session id on the web gets that Skills session's
     * Claude Code session id, not waiting.
     */
    @Test
    void sessionOf_sessionOfTheRunsAgent_returnsItsClaudeCodeSessionId() {
        AgentRun run = run(agentId, REMOTE_SESSION_ID, AgentRunState.SUCCEEDED);
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId), Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of(link(agentId, REMOTE_SESSION_ID, SKILLS_SESSION_ID)));

        AgentRunSession result = linker.sessionOf(run);

        assertThat(result).isEqualTo(new AgentRunSession(SKILLS_SESSION_ID, false));
    }

    /**
     * A running run whose session Skills has not recorded yet has no session, and Skills is not asked which sessions wait.
     */
    @Test
    void sessionOf_noRecordingYet_returnsNull() {
        AgentRun run = run(agentId, REMOTE_SESSION_ID, AgentRunState.RUNNING);
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId), Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of());

        AgentRunSession result = linker.sessionOf(run);

        assertThat(result).isNull();
        verify(sessionQueryService, never()).findWaitingSessionIds(any(), any());
    }

    // A run that has not started has no session on the web, so Skills is not asked.
    /**
     * A queued run without a session id has no session, and no recorded session is read.
     */
    @Test
    void sessionOf_runWithoutSession_returnsNullWithoutAQuery() {
        AgentRun run = run(agentId, null, AgentRunState.QUEUED);

        AgentRunSession result = linker.sessionOf(run);

        assertThat(result).isNull();
        verify(sessionQueryService, never()).findRemoteLinks(any(), any(), any());
    }

    /**
     * A RUNNING run whose linked Skills session waits is returned with that session and marked waiting.
     */
    @Test
    void sessionsOf_runningRunWhoseSessionWaits_isWaiting() {
        AgentRun run = run(agentId, REMOTE_SESSION_ID, AgentRunState.RUNNING);
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId), Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of(link(agentId, REMOTE_SESSION_ID, SKILLS_SESSION_ID)));
        when(sessionQueryService.findWaitingSessionIds(organizationId, Set.of(SKILLS_SESSION_ID)))
                .thenReturn(Set.of(SKILLS_SESSION_ID));

        Map<UUID, AgentRunSession> result = linker.sessionsOf(organizationId, List.of(run));

        assertThat(result).containsExactlyEntriesOf(Map.of(run.getId(), new AgentRunSession(SKILLS_SESSION_ID, true)));
    }

    // The session of a run that ended stays idle for good; nobody is expected to answer it, so it never waits.
    /**
     * A FAILED run keeps its linked session but is not waiting, and its session is left out of the question which
     * sessions wait.
     */
    @Test
    void sessionsOf_endedRunsSession_isNotWaitingAndItsSessionIsNotAsked() {
        AgentRun ended = run(agentId, REMOTE_SESSION_ID, AgentRunState.FAILED);
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId), Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of(link(agentId, REMOTE_SESSION_ID, SKILLS_SESSION_ID)));

        Map<UUID, AgentRunSession> result = linker.sessionsOf(organizationId, List.of(ended));

        assertThat(result.get(ended.getId()).waiting()).isFalse();
        verify(sessionQueryService).findWaitingSessionIds(organizationId, Set.of());
    }

    // Two agents of one organization may both have recorded a session that names the same id; each run
    // gets the session of its own agent, so one agent's run never opens another's session.
    /**
     * Two runs of two agents with the same session id on the web each link to their own agent's Skills session, and a run
     * without a session id gets no entry.
     */
    @Test
    void skillsSessionIdsOf_sameRemoteIdForTwoAgents_linksEachRunToItsOwnAgentsSession() {
        UUID otherAgentId = UUID.randomUUID();
        AgentRun ownRun = run(agentId, REMOTE_SESSION_ID);
        AgentRun otherRun = run(otherAgentId, REMOTE_SESSION_ID);
        AgentRun notStarted = run(agentId, null);
        String otherSkillsSessionId = "9b8a7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d";
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId, otherAgentId),
                Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of(link(agentId, REMOTE_SESSION_ID, SKILLS_SESSION_ID),
                        link(otherAgentId, REMOTE_SESSION_ID, otherSkillsSessionId)));

        Map<UUID, String> result = linker.skillsSessionIdsOf(organizationId, List.of(ownRun, otherRun, notStarted));

        assertThat(result)
                .containsExactlyInAnyOrderEntriesOf(Map.of(ownRun.getId(), SKILLS_SESSION_ID,
                        otherRun.getId(), otherSkillsSessionId));
    }

    // Only the agent's sessions are read, so another user's session naming the run's id is never offered;
    // a row of another user is ignored all the same.
    /**
     * A recorded session under the run's session id that belongs to another user is not linked, so the run gets no
     * entry.
     */
    @Test
    void skillsSessionIdsOf_sessionOfAnotherUser_isNotLinked() {
        AgentRun run = run(agentId, REMOTE_SESSION_ID);
        when(sessionQueryService.findRemoteLinks(organizationId, Set.of(agentId), Set.of(REMOTE_SESSION_ID)))
                .thenReturn(List.of(link(UUID.randomUUID(), REMOTE_SESSION_ID, SKILLS_SESSION_ID)));

        Map<UUID, String> result = linker.skillsSessionIdsOf(organizationId, List.of(run));

        assertThat(result).isEmpty();
    }
}
