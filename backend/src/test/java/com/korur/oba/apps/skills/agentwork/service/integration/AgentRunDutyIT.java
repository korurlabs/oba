package com.korur.oba.apps.skills.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentRunFireClaim;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.shrine.identity.entity.User;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Proves on the real database how a run of a standing duty is claimed, started and ended. A duty run names no ticket,
 * so its duty takes the part the ticket has for other runs: the claim and the start ask it whether the run is still
 * wanted, and the start and every end of the run take the duty's row before the run's row.
 *
 * Bigger picture:
 * A test about the end of a run stores the RUNNING run directly, so it does not depend on the start. Only the test that
 * finishes a started run goes through both, to prove that a started duty run can end without a ticket.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
@DisplayName("Claiming, starting and ending the runs of a standing duty")
class AgentRunDutyIT extends AbstractAgentRunIT {

    private String agentId;
    private User agent;
    private UUID organizationId;
    private UUID dutyId;

    @Autowired
    private DutyQueryService dutyQueryService;

    @Autowired
    private AgentRunQueryService agentRunQueryService;

    @BeforeEach
    void setUpDuty() throws Exception {
        agentId = fireableAgent();
        agent = userRepository.findById(UUID.fromString(agentId)).orElseThrow();
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(agentId);
    }

    @Test
    @DisplayName("Two claims at the same moment fire the queued duty run once")
    void twoClaimsAtOnce_fireTheDutyRunOnce() throws Exception {
        // Arrange: one duty run waits.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        UUID agentUserId = UUID.fromString(agentId);
        ExecutorService executor = pool(2);
        List<Optional<AgentRunFireClaim>> claims = new ArrayList<>();

        // Act: both claims wait on the agent's fire lock, which a transaction of the test holds, then run.
        try {
            Holder fireLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                    AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentId), true);
            List<Future<Optional<AgentRunFireClaim>>> pending = startAll(executor,
                    List.<Callable<Optional<AgentRunFireClaim>>>of(
                            () -> agentRunService.claimNextFire(organizationId, agentUserId),
                            () -> agentRunService.claimNextFire(organizationId, agentUserId)));
            awaitBlockedSessions(2);
            fireLock.end();
            for (Future<Optional<AgentRunFireClaim>> claim : pending) {
                claims.add(claim.get(60, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }

        // Assert: one claim got the run, which counts one fire.
        int claimsWithARun = 0;
        for (Optional<AgentRunFireClaim> claim : claims) {
            if (claim.isPresent()) {
                claimsWithARun++;
            }
        }
        assertEquals(1, claimsWithARun, "one claim fires: " + claims);
        assertNotNull(run(runId).get("fired_at"));
        assertEquals(1, run(runId).get("fire_count"));
    }

    @Test
    @DisplayName("A session that starts its duty run gets the goal and the workflow of the duty, and the run is running")
    void sessionStartsTheDutyRun_getsItsBrief() throws Exception {
        // Arrange: a run of the active duty waits.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);

        // Act: the agent's session starts it with the agent's machine token.
        ResultActions answer = startOverHttp(agentId, runId, "session-duty");

        // Assert
        // The brief names the work of the duty.
        answer.andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runId").value(runId))
                .andExpect(jsonPath("$.data.kind").value("DUTY"))
                .andExpect(jsonPath("$.data.agentUserId").value(agentId))
                .andExpect(jsonPath("$.data.deadlineAt").isNotEmpty())
                .andExpect(jsonPath("$.data.goal").value("Sample goal"))
                .andExpect(jsonPath("$.data.workflowPath").value(".agents/workflows/sample-workflow.md"));
        // It names no ticket, repository, branch or plan.
        answer.andExpect(jsonPath("$.data.ticket").doesNotExist())
                .andExpect(jsonPath("$.data.repository").doesNotExist())
                .andExpect(jsonPath("$.data.branch").doesNotExist())
                .andExpect(jsonPath("$.data.approvedPlan").doesNotExist())
                .andExpect(jsonPath("$.data.earlierPlans").isEmpty())
                .andExpect(jsonPath("$.data.chatInputs").isEmpty());
        // The run is stored as running with its session and deadline, and with no ticket text.
        Map<String, Object> stored = run(runId);
        assertEquals("RUNNING", stored.get("state"));
        assertEquals("session-duty", stored.get("session_id"));
        assertNotNull(stored.get("deadline_at"));
        assertNull(stored.get("served_title"));
        assertNull(stored.get("served_description"));
        assertNull(stored.get("served_sha256"));
    }

    @ParameterizedTest
    @CsvSource({
            "STOPPED, false, DUTY_STOPPED",
            "PAUSED, false, DUTY_CHANGED",
            "ACTIVE, true, DUTY_CHANGED"
    })
    @DisplayName("The start of a run its duty no longer wants answers 409 SKL_AGW_052, and the run stays cancelled")
    void dutyNoLongerWantsTheRun_startIsRefusedAndTheCancelIsKept(String status, boolean givenToAnotherAgent,
            String reason) throws Exception {
        // Arrange: the duty was stopped, paused or given to another agent while its run waited.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        String dutyAgentId = agentId;
        if (givenToAnotherAgent) {
            dutyAgentId = fireableAgent();
        }
        jdbcTemplate.update("UPDATE skills.duties SET status = ?::skills_duty_status_enum, agent_user_id = ?::uuid "
                + "WHERE id = ?", status, dutyAgentId, dutyId);

        // Act: the agent's session asks to start the run.
        ResultActions answer = startOverHttp(agentId, runId, "session-duty");

        // Assert
        // The session is told to stop, without further values.
        answer.andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_052"))
                .andExpect(jsonPath("$.error.errorValues").doesNotExist());
        // The cancel is stored although the call was refused.
        Map<String, Object> stored = run(runId);
        assertEquals("CANCELLED", stored.get("state"));
        assertEquals(reason, stored.get("failure_reason"));
        assertNull(stored.get("started_at"));
    }

    @Test
    @DisplayName("A second start of a duty run answers 409 SKL_AGW_017, and the first session keeps the run")
    void secondStartOfTheDutyRun_isRefusedAndKeepsTheFirstSession() throws Exception {
        // Arrange: a session has started the run.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        agentRunService.start(agent, UUID.fromString(runId), "session-first", null, null);

        // Act: another session asks to start it again.
        ResultActions answer = startOverHttp(agentId, runId, "session-second");

        // Assert: the second session is refused, and the run belongs to the first.
        answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SKL_AGW_017"));
        assertEquals("RUNNING", run(runId).get("state"));
        assertEquals("session-first", run(runId).get("session_id"));
    }

    @Test
    @DisplayName("Of two sessions that start a duty run at the same moment one gets it")
    void twoStartsAtOnce_startTheDutyRunOnce() throws Exception {
        // Arrange: one duty run waits.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        ExecutorService executor = pool(2);
        List<AgentRun> started = new ArrayList<>();
        List<ConflictException> refused = new ArrayList<>();

        // Act: both starts read the run as queued and wait on the agent's fire lock, which the test holds, then run.
        try {
            Holder fireLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                    AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentId), true);
            List<Future<AgentRun>> starts = startAll(executor, List.<Callable<AgentRun>>of(
                    () -> agentRunService.start(agent, UUID.fromString(runId), "session-a", null, null),
                    () -> agentRunService.start(agent, UUID.fromString(runId), "session-b", null, null)));
            awaitBlockedSessions(2);
            fireLock.end();
            for (Future<AgentRun> start : starts) {
                try {
                    started.add(start.get(60, TimeUnit.SECONDS));
                } catch (ExecutionException failure) {
                    refused.add(assertInstanceOf(ConflictException.class, failure.getCause()));
                }
            }
        } finally {
            executor.shutdownNow();
        }

        // Assert: one session has the run, and the other is told that it is not queued.
        assertEquals(1, started.size(), "one start wins");
        assertEquals(1, refused.size(), "the other start is refused");
        assertEquals("SKL_AGW_017", refused.getFirst().getErrorCode());
        assertEquals("RUNNING", run(runId).get("state"));
        assertEquals(started.getFirst().getSessionId(), run(runId).get("session_id"));
    }

    @Test
    @DisplayName("Another agent of the organization cannot start the duty run: 403 SKL_AGW_001, and it stays queued")
    void anotherAgentStartsTheDutyRun_isForbidden() throws Exception {
        // Arrange: a duty run of the agent waits.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);

        // Act: a session of another agent asks to start it.
        ResultActions answer = startOverHttp(fireableAgent(), runId, "session-other-agent");

        // Assert: the start is forbidden, and the run still waits for its own agent.
        answer.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("SKL_AGW_001"));
        assertEquals("QUEUED", run(runId).get("state"));
        assertNull(run(runId).get("session_id"));
    }

    @Test
    @DisplayName("A start waits for a stop of the duty that is being saved, before it takes the run, and then refuses")
    void startDuringAStopOfTheDuty_waitsAndCancelsTheRun() throws Exception {
        // Arrange: a duty run waits.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        AtomicInteger holderPid = new AtomicInteger();
        ExecutorService executor = pool(1);

        // Act and Assert: the start waits for the stop, then is refused.
        try {
            // A transaction of the test stops the duty and does not commit yet.
            Holder stop = hold(executor, () -> {
                holderPid.set(backendPid());
                jdbcTemplate.update("UPDATE skills.duties SET status = 'STOPPED'::skills_duty_status_enum WHERE id = ?",
                        dutyId);
            }, true);
            Future<AgentRun> start = executor.submit(
                    () -> agentRunService.start(agent, UUID.fromString(runId), "session-duty", null, null));
            awaitSessionBlockedBy(holderPid.get());
            // While the start waits, nobody holds the run row, so the duty row was asked for first.
            assertEquals(1, jdbcTemplate.queryForList(
                    "SELECT id FROM skills.agent_runs WHERE id = ?::uuid AND state = 'QUEUED' FOR UPDATE NOWAIT",
                    runId).size());
            stop.end();
            ExecutionException failure = assertThrows(ExecutionException.class, () -> start.get(60, TimeUnit.SECONDS));
            assertEquals("SKL_AGW_052",
                    assertInstanceOf(ConflictException.class, failure.getCause()).getErrorCode());
        } finally {
            executor.shutdownNow();
        }
        // The run is stored as cancelled because a person stopped its duty.
        assertEquals("CANCELLED", run(runId).get("state"));
        assertEquals("DUTY_STOPPED", run(runId).get("failure_reason"));
    }

    @Test
    @DisplayName("A duty run whose workflow is not released answers 409 SKL_AGW_026 and is stored as failed")
    void dutyWorkflowNotReleased_startIsRefusedAndTheFailureIsKept() throws Exception {
        // Arrange: no repository of the organization has a release any more.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        unpublishAgentWorkflows();

        // Act: the agent's session asks to start the run.
        ResultActions answer = startOverHttp(agentId, runId, "session-duty");

        // Assert: the refusal names the workflow of the duty, and the failure is stored although the call was refused.
        answer.andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_026"))
                .andExpect(jsonPath("$.error.errorValues.workflow").value("sample-workflow"));
        assertEquals("FAILED", run(runId).get("state"));
        assertEquals("WORKFLOW_NOT_PUBLISHED", run(runId).get("failure_reason"));
    }

    @Test
    @DisplayName("A duty run that was started can be finished")
    void startedDutyRun_canBeFinished() {
        // Arrange: the agent's session has started the run.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        agentRunService.start(agent, UUID.fromString(runId), "session-duty", null, null);

        // Act: the session finishes it and reports nothing.
        agentRunService.finish(agent, UUID.fromString(runId), null);

        // Assert: the run has succeeded.
        assertEquals("SUCCEEDED", run(runId).get("state"));
    }

    @Test
    @DisplayName("A session that fails its duty run ends it as FAILED with its reason")
    void sessionFailsTheDutyRun_endsItAsFailed() {
        // Arrange: the duty run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);

        // Act: the session fails it.
        AgentRunResponse response = agentRunService.fail(agent, UUID.fromString(runId),
                new AgentRunFailRequest("VERIFICATION_FAILED", "The check did not pass."));

        // Assert: the run is stored as failed, with the reason and the time it ended.
        assertEquals(AgentRunState.FAILED, response.state());
        Map<String, Object> stored = run(runId);
        assertEquals("FAILED", stored.get("state"));
        assertEquals("VERIFICATION_FAILED", stored.get("failure_reason"));
        assertNotNull(stored.get("finished_at"));
    }

    @Test
    @DisplayName("A duty run finishes without a pull request")
    void finishWithoutPullRequest_succeeds() {
        // Arrange: the duty run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);

        // Act: the session finishes it and reports nothing.
        AgentRunResponse response = agentRunService.finish(agent, UUID.fromString(runId), null);

        // Assert: the run has succeeded and holds no failure reason.
        assertEquals(AgentRunState.SUCCEEDED, response.state());
        assertEquals("SUCCEEDED", run(runId).get("state"));
        assertNull(run(runId).get("failure_reason"));
    }

    @Test
    @DisplayName("A running duty run finishes although its duty was given to another agent meanwhile")
    void dutyGivenToAnotherAgentWhileRunning_runCanFinish() throws Exception {
        // Arrange: the duty is given to another agent while the run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        jdbcTemplate.update("UPDATE skills.duties SET agent_user_id = ?::uuid WHERE id = ?", fireableAgent(), dutyId);

        // Act: the session that works on the run finishes it.
        agentRunService.finish(agent, UUID.fromString(runId), null);

        // Assert: the run has succeeded.
        assertEquals("SUCCEEDED", run(runId).get("state"));
    }

    @Test
    @DisplayName("The end of a duty run waits for a change of its duty that is being saved, before it takes the run")
    void endDuringAChangeOfTheDuty_waitsForTheChange() throws Exception {
        // Arrange: the duty run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        AtomicInteger holderPid = new AtomicInteger();
        ExecutorService executor = pool(1);

        // Act and Assert: the end of the run waits for the change, then fails the run.
        try {
            // A transaction of the test changes the duty and does not commit yet.
            Holder change = hold(executor, () -> {
                holderPid.set(backendPid());
                jdbcTemplate.update("UPDATE skills.duties SET status = 'PAUSED'::skills_duty_status_enum WHERE id = ?",
                        dutyId);
            }, true);
            Future<AgentRunResponse> fail = executor.submit(() -> agentRunService.fail(agent,
                    UUID.fromString(runId), new AgentRunFailRequest("VERIFICATION_FAILED", null)));
            awaitSessionBlockedBy(holderPid.get());
            // While the fail waits, nobody holds the run row, so the duty row was asked for first.
            assertEquals(1, jdbcTemplate.queryForList(
                    "SELECT id FROM skills.agent_runs WHERE id = ?::uuid AND state = 'RUNNING' FOR UPDATE NOWAIT",
                    runId).size());
            change.end();
            assertEquals(AgentRunState.FAILED, fail.get(60, TimeUnit.SECONDS).state());
        } finally {
            executor.shutdownNow();
        }
        assertEquals("FAILED", run(runId).get("state"));
    }

    @Test
    @DisplayName("Another organization cannot lock the duty")
    void dutyLockOfAnotherOrganization_findsNothing() {
        // Arrange: a second organization.
        UUID otherOrganizationId = newTenant().organization().getId();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        // Act: each organization locks the duty.
        Boolean lockedByAnother = transaction.execute(
                (TransactionStatus status) -> dutyQueryService.lockDuty(otherOrganizationId, dutyId));
        Boolean lockedByItsOwn = transaction.execute(
                (TransactionStatus status) -> dutyQueryService.lockDuty(organizationId, dutyId));

        // Assert: only its own organization finds it.
        assertFalse(lockedByAnother);
        assertTrue(lockedByItsOwn);
    }

    @Test
    @DisplayName("A duty lock outside a transaction is refused, because nothing would hold it")
    void dutyLockWithoutATransaction_isRefused() {
        // Arrange: the organization has an active duty, and no transaction is open.

        // Act and Assert: the lock is refused.
        assertThrows(IllegalTransactionStateException.class,
                () -> dutyQueryService.lockDuty(organizationId, dutyId));
    }

    @Test
    @DisplayName("Locking a running duty run outside a transaction is refused, because nothing would hold the locks")
    void runningDutyRunLockWithoutATransaction_isRefused() {
        // Arrange: a running run of the active duty, and no transaction is open.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);

        // Act and Assert: the lock is refused.
        assertThrows(IllegalTransactionStateException.class,
                () -> agentRunQueryService.lockRunningDutyRun(agent, UUID.fromString(runId)));
    }

    @Test
    @DisplayName("A locked running duty run holds the rows of the duty and the run until the transaction ends")
    void runningDutyRunLock_holdsTheDutyAndTheRunUntilTheTransactionEnds() throws Exception {
        // Arrange: a running run of the active duty.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        AtomicReference<AgentRun> locked = new AtomicReference<>();
        ExecutorService executor = pool(1);

        // Act and Assert: the rows are held while the transaction is open, and free after it.
        try {
            // A transaction of the test locks the run and does not commit yet.
            Holder writer = hold(executor,
                    () -> locked.set(agentRunQueryService.lockRunningDutyRun(agent, UUID.fromString(runId))), true);
            try {
                // The caller got the run with what it needs to write for the duty.
                assertEquals(UUID.fromString(runId), locked.get().getId());
                assertEquals(dutyId, locked.get().getDutyId());
                assertEquals(organizationId, locked.get().getOrganizationId());
                // Another connection skips both rows, because they are locked.
                assertEquals(0, unlockedDutyRows(), "the duty row is held");
                assertEquals(0, unlockedRunRows(runId), "the run row is held");
            } finally {
                writer.end();
            }
            // Once the transaction has ended, both rows can be locked again.
            assertEquals(1, unlockedDutyRows(), "the duty row is free");
            assertEquals(1, unlockedRunRows(runId), "the run row is free");
        } finally {
            executor.shutdownNow();
        }
    }

    // The number of rows of the duty that another connection can lock at once: a locked row is skipped, not waited for.
    private int unlockedDutyRows() {
        return jdbcTemplate.queryForList("SELECT id FROM skills.duties WHERE id = ? FOR UPDATE SKIP LOCKED", dutyId)
                .size();
    }

    // The same number for the row of the run.
    private int unlockedRunRows(String runId) {
        return jdbcTemplate.queryForList(
                "SELECT id FROM skills.agent_runs WHERE id = ?::uuid FOR UPDATE SKIP LOCKED", runId).size();
    }

    // Asks to start the run as a session of the agent does, with a machine token of that agent.
    private ResultActions startOverHttp(String callingAgentId, String runId, String sessionId) throws Exception {
        String machineToken = issueMachineToken(callingAgentId);
        return mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"),
                "{\"sessionId\":\"" + sessionId + "\"}"));
    }
}
