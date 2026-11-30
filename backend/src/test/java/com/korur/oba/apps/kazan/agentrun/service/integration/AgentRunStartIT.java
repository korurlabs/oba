package com.korur.oba.apps.kazan.agentrun.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunState;
import com.korur.oba.apps.kazan.agentrun.helper.AgentRunTicketText;
import com.korur.oba.apps.kazan.agentrun.support.AbstractAgentRunIT;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.shrine.identity.entity.User;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A session's start of a run on the real database. The start is one conditional update from QUEUED to
 * RUNNING, so of two sessions that start the same run only the first finds it QUEUED, however close they
 * come; the other is refused with 409 KAZ_STA_022 and changes nothing. A session that sends no URL keeps
 * the one the fire stored.
 *
 * The run comes from a person's assignment and its fire, through the real endpoints and the routine
 * executor, so it holds the session URL of the fire as a started run would. A start records the active
 * version of the run's workflow, which the run keeps after a later publish; a run whose workflow has no
 * published version fails at its start, and the failure is kept although the start answers 409.
 */
class AgentRunStartIT extends AbstractAgentRunIT {

    private String agentId;
    private String ticketId;
    private String runId;
    private User agent;

    @BeforeEach
    void setUpFiredRun() throws Exception {
        agentId = fireableAgent();
        ticketId = createTicket(agentId);
        runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        agent = userRepository.findById(UUID.fromString(agentId)).orElseThrow();
    }

    /**
     * Both starts read the run as QUEUED while a transaction of the test holds its row, so both reach the
     * conditional update before either has written. The first update moves the run; the second finds it
     * RUNNING once the first commits.
     */
    @Test
    void start_twoSessionsStartTheRunAtOnce_startsItOnceAndRefusesTheOtherWith409NotQueued() throws Exception {
        ExecutorService executor = pool(2);
        List<Object> outcomes = new ArrayList<>();
        try {
            Holder rowLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM kazan.ticket_agent_runs WHERE id = ?::uuid FOR UPDATE", runId), true);
            List<Future<AgentRun>> starts = startAll(executor, List.<Callable<AgentRun>>of(
                    () -> agentRunService.start(agent, UUID.fromString(runId), "session-a", null),
                    () -> agentRunService.start(agent, UUID.fromString(runId), "session-b", null)));
            awaitBlockedSessions(2);
            rowLock.end();
            for (Future<AgentRun> start : starts) {
                outcomes.add(outcomeOf(start));
            }
        } finally {
            executor.shutdownNow();
        }

        List<AgentRun> started = outcomes.stream().filter(AgentRun.class::isInstance).map(AgentRun.class::cast).toList();
        List<ConflictException> refused = outcomes.stream().filter(ConflictException.class::isInstance)
                .map(ConflictException.class::cast).toList();
        assertEquals(1, started.size(), "exactly one start wins: " + outcomes);
        assertEquals(1, refused.size(), "the other start is refused: " + outcomes);
        assertEquals("KAZ_STA_022", refused.get(0).getErrorCode());
        assertEquals(Map.of("runId", runId, "state", "RUNNING"), refused.get(0).getErrorValues());

        Map<String, Object> stored = run(runId);
        assertEquals(AgentRunState.RUNNING, started.get(0).getState());
        assertEquals("RUNNING", stored.get("state"));
        assertEquals(started.get(0).getSessionId(), stored.get("session_id"));
        assertEquals(SESSION_URL, stored.get("session_url"), "a start without a URL keeps the fire's URL");
        assertNotNull(stored.get("started_at"));
        assertNotNull(stored.get("deadline_at"));
        assertNull(stored.get("finished_at"));
        assertEquals(TITLE, stored.get("served_title"));
        assertEquals(AgentRunTicketText.sha256(TITLE, null), stored.get("served_sha256"));
        assertEquals("IN_PROGRESS", ticketStatus(ticketId), "the started run moves its sprint ticket");
    }

    @Test
    void start_sessionSendsItsOwnUrl_storesThatUrl() {
        String sessionUrl = "https://claude.ai/code/session_started";

        agentRunService.start(agent, UUID.fromString(runId), "session-own-url", sessionUrl);

        Map<String, Object> stored = run(runId);
        assertEquals("RUNNING", stored.get("state"));
        assertEquals(sessionUrl, stored.get("session_url"));
    }

    @Test
    void start_publishedWorkflow_recordsTheActiveVersionAndKeepsItAfterALaterPublish() throws Exception {
        String served = activeWorkflowVersionId(AgentWorkflowConstant.WORKFLOW_PLAN);

        agentRunService.start(agent, UUID.fromString(runId), "session-workflow", null);
        mockMvc.perform(in(tenant, post("/kazan/agent-workflows"), ownerJwt(tenant),
                        workflowBody(AgentWorkflowConstant.WORKFLOW_PLAN, "Follow the changed plan loop.")))
                .andExpect(status().isCreated());

        assertEquals(served, run(runId).get("workflow_version_id"));
        assertNotEquals(served, activeWorkflowVersionId(AgentWorkflowConstant.WORKFLOW_PLAN));
    }

    @Test
    void start_workflowNotPublished_failsTheRunKeepsTheFailureAndAnswers409() {
        unpublishAgentWorkflows();

        ConflictException refused = assertThrows(ConflictException.class,
                () -> agentRunService.start(agent, UUID.fromString(runId), "session-unpublished", null));

        assertEquals("KAZ_STA_031", refused.getErrorCode());
        assertEquals(Map.of("runId", runId, "workflow", AgentWorkflowConstant.WORKFLOW_PLAN), refused.getErrorValues());
        Map<String, Object> stored = run(runId);
        assertEquals("FAILED", stored.get("state"));
        assertEquals("WORKFLOW_NOT_PUBLISHED", stored.get("failure_reason"));
        assertNull(stored.get("started_at"));
        assertNull(stored.get("workflow_version_id"));
        assertEquals("TODO", ticketStatus(ticketId));
        assertEquals(1L, agentCommentsContaining(ticketId, agentId, "the workflow agent-run-plan has no published"));
    }

    /** The run a start returned, or the failure it threw. */
    private static Object outcomeOf(Future<AgentRun> start) throws Exception {
        try {
            return start.get(60, TimeUnit.SECONDS);
        } catch (ExecutionException failure) {
            return assertInstanceOf(ConflictException.class, failure.getCause());
        }
    }
}
