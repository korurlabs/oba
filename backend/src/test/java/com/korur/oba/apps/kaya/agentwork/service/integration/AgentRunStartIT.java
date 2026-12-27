package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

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
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.shrine.identity.entity.User;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A session's start of a run on the real database. The start is one conditional update from QUEUED to
 * RUNNING, so of two sessions that start the same run only the first finds it QUEUED, however close they
 * come; the other is refused with 409 KAY_AGW_017 and changes nothing. A session that sends no URL keeps
 * the one the fire stored.
 *
 * The run comes from a person's assignment and its fire, through the real endpoints and the routine
 * executor, so it holds the session URL of the fire as a started run would. A start records the active
 * version of the run's workflow, which the run keeps after a later publish; a run whose workflow has no
 * published version fails at its start, and the failure is kept although the start answers 409.
 *
 * A start counts the agent's RUNNING runs under the agent's fire lock, so two starts at once never take an
 * agent past its two sessions. It locks the ticket row before the run row, the order a ticket update keeps,
 * so a start and a person's change of the same ticket never wait on each other.
 */
class AgentRunStartIT extends AbstractAgentRunIT {

    private String agentId;
    private String ticketId;
    private String runId;
    private User agent;

    @Autowired
    private AgentRunRepository agentRunRepository;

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
                    "SELECT id FROM kaya.agent_runs WHERE id = ?::uuid FOR UPDATE", runId), true);
            List<Future<AgentRun>> starts = startAll(executor, List.<Callable<AgentRun>>of(
                    () -> agentRunService.start(agent, UUID.fromString(runId), "session-a", null, null),
                    () -> agentRunService.start(agent, UUID.fromString(runId), "session-b", null, null)));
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
        assertEquals("KAY_AGW_017", refused.get(0).getErrorCode());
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

    /**
     * A session that sends its own URL when it starts the fired run moves the run to RUNNING and stores that URL in
     * place of the one the fire stored.
     */
    @Test
    void start_sessionSendsItsOwnUrl_storesThatUrl() {
        String sessionUrl = "https://claude.ai/code/session_started";

        agentRunService.start(agent, UUID.fromString(runId), "session-own-url", sessionUrl, null);

        Map<String, Object> stored = run(runId);
        assertEquals("RUNNING", stored.get("state"));
        assertEquals(sessionUrl, stored.get("session_url"));
    }

    /**
     * A start of a plan run whose workflow has no published version is refused with 409 (error code KAY_AGW_026) naming
     * the run and the plan workflow. The refusal does not roll back the failure: the run is stored as FAILED with the
     * workflow-not-published reason and no start time, the ticket stays TODO, and the agent comments once that the
     * repository's current release does not deliver the plan workflow.
     */
    @Test
    void start_workflowNotPublished_failsTheRunKeepsTheFailureAndAnswers409() {
        unpublishAgentWorkflows();

        ConflictException refused = assertThrows(ConflictException.class,
                () -> agentRunService.start(agent, UUID.fromString(runId), "session-unpublished", null, null));

        assertEquals("KAY_AGW_026", refused.getErrorCode());
        assertEquals(Map.of("runId", runId, "workflow", AgentWorkflowConstant.WORKFLOW_PLAN), refused.getErrorValues());
        Map<String, Object> stored = run(runId);
        assertEquals("FAILED", stored.get("state"));
        assertEquals("WORKFLOW_NOT_PUBLISHED", stored.get("failure_reason"));
        assertNull(stored.get("started_at"));
        assertEquals("TODO", ticketStatus(ticketId));
        assertEquals(1L, agentCommentsContaining(ticketId, agentId,
                "the current release of its repository in the Agents app does not deliver .agents/workflows/agent-run-plan.md"));
    }

    /**
     * The agent already runs one session and has two more runs QUEUED on other tickets. A transaction of the
     * test holds the agent's fire lock until both starts wait on it, so each counts the RUNNING runs only once
     * the other has finished: the first finds one and starts, the second finds two and is refused.
     */
    @Test
    void start_twoStartsWhileTheAgentRunsOneSession_startsOneAndRefusesTheOtherAsBusy() throws Exception {
        agentRunService.start(agent, UUID.fromString(runId), "session-first", null, null);
        BuildRun second = queuedBuildRun(agentId);
        BuildRun third = queuedBuildRun(agentId);
        awaitFireRoundsDone();
        ExecutorService executor = pool(2);
        List<Object> outcomes = new ArrayList<>();
        try {
            Holder fireLock = hold(executor,
                    () -> agentRunRepository.lockFires(AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentId), false);
            List<Future<AgentRun>> starts = startAll(executor, List.<Callable<AgentRun>>of(
                    () -> agentRunService.start(agent, UUID.fromString(second.runId()), "session-second", null, null),
                    () -> agentRunService.start(agent, UUID.fromString(third.runId()), "session-third", null, null)));
            awaitBlockedSessions(2);
            fireLock.end();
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
        assertEquals("KAY_AGW_020", refused.get(0).getErrorCode());
        assertEquals(2L, count("SELECT count(*) FROM kaya.agent_runs WHERE agent_user_id = ?::uuid "
                + "AND state = 'RUNNING'::kaya_agent_run_state_enum", agentId));
        String refusedRunId = started.get(0).getId().toString().equals(second.runId()) ? third.runId() : second.runId();
        assertEquals("QUEUED", run(refusedRunId).get("state"), "the refused run waits QUEUED");
        assertNull(run(refusedRunId).get("session_id"));
    }

    /**
     * A transaction of the test holds the ticket row until the session's start of the run and the person's
     * move of the ticket to DONE both wait on it. The start holds the agent's fire lock and takes the ticket
     * row before the run row; the update writes the ticket row before it cancels the run. Whichever goes
     * first, the other waits for its commit instead of holding a row the first needs, so both finish and
     * the run ends CANCELLED.
     */
    @Test
    void start_whileAPersonMovesItsTicketToDone_bothFinishWithoutADeadlock() throws Exception {
        awaitFireRoundsDone();
        ExecutorService executor = pool(2);
        Object startOutcome;
        MvcResult update;
        try {
            Holder ticketRow = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM kazan.tickets WHERE id = ?::uuid FOR UPDATE", ticketId), false);
            Future<AgentRun> start = executor.submit(
                    () -> agentRunService.start(agent, UUID.fromString(runId), "session-locks", null, null));
            Future<MvcResult> moveToDone = executor.submit(() -> updateTicketStatus(ticketId, "DONE"));
            awaitBlockedSessions(2);
            ticketRow.end();
            startOutcome = outcomeOf(start);
            update = moveToDone.get(60, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertEquals(200, update.getResponse().getStatus(), update.getResponse().getContentAsString());
        if (startOutcome instanceof ConflictException refused) {
            assertEquals("KAY_AGW_018", refused.getErrorCode(), "a start after the move finds its ticket closed");
        }
        assertEquals("DONE", ticketStatus(ticketId));
        assertEquals("CANCELLED", run(runId).get("state"));
    }

    @Test
    @DisplayName("A session that starts a duty run is answered 409 KAY_AGW_050, and the run stays as it was")
    void dutyRun_isRefusedAndStaysAsItWas() throws Exception {
        // Arrange
        // A duty run of the agent is queued, and the agent's session holds its machine token.
        String dutyRunId = insertDutyRun(agentId, AgentRunState.QUEUED);
        String machineToken = issueMachineToken(agentId);
        // Note the run as stored before the start.
        Map<String, Object> dutyRunBefore = run(dutyRunId);

        // Act: the session asks to start the run.
        ResultActions answer = mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + dutyRunId + "/start"),
                "{\"sessionId\":\"session-duty\"}"));

        // Assert
        // The answer says that duty runs are switched off.
        answer.andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAY_AGW_050"));
        // The run is stored as before: QUEUED, without a session or an end.
        assertEquals(dutyRunBefore, run(dutyRunId));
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
