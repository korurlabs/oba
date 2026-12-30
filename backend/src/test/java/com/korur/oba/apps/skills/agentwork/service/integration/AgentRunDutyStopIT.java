package com.korur.oba.apps.skills.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.service.DutyService;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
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
 * Purpose:
 * Proves on the real database that a person who stops a standing duty ends its open run with it: in one commit, without
 * touching any other run, and with exactly one end when a start or a finish arrives at the same moment.
 *
 * Bigger picture:
 * The stop takes the duty's row before the run's row, as the start and every end of a duty run do, so two of them never
 * wait for each other in a circle. A race test holds the first call in a transaction of its own and waits until the
 * second call is blocked by it, so each order really happens.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("Ending the open run of a standing duty that is stopped")
class AgentRunDutyStopIT extends AbstractAgentRunIT {

    private static final String DUTY_STOPPED = "DUTY_STOPPED";

    private String agentId;
    private User agent;
    private User admin;
    private UUID organizationId;
    private UUID dutyId;

    @Autowired
    private DutyService dutyService;

    @BeforeEach
    void setUpDuty() throws Exception {
        agentId = fireableAgent();
        agent = userRepository.findById(UUID.fromString(agentId)).orElseThrow();
        admin = tenant.admin().getUser();
        organizationId = tenant.organization().getId();
        dutyId = insertActiveDuty(agentId);
    }

    @ParameterizedTest(name = "{0}, fired: {1}")
    @CsvSource({
            "QUEUED, false",
            "QUEUED, true",
            "RUNNING, false"
    })
    @DisplayName("A stop cancels the open run of the duty, queued or running, and says that the duty was stopped")
    void openRun_isCancelledWithTheStop(AgentRunState state, boolean fired) {
        // Arrange: the duty has an open run.
        String runId = insertDutyRun(dutyId, agentId, state);
        if (fired) {
            jdbcTemplate.update("UPDATE skills.agent_runs SET fired_at = now(), fire_count = 1 WHERE id = ?::uuid",
                    runId);
        }

        // Act: the admin stops the duty.
        DutyDetailResponse stopped = stopDuty();

        // Assert: the duty is stopped, and the run is cancelled with the reason and the time it ended.
        assertEquals(DutyStatus.STOPPED, stopped.status());
        assertEquals("STOPPED", storedDutyStatus());
        assertCancelledByTheStop(runId);
    }

    @Test
    @DisplayName("A finish that arrives while the duty is being stopped waits, then answers SKL_AGW_019")
    void stopBeforeFinish_finishIsRefusedAndTheRunStaysCancelled() throws Exception {
        // Arrange: the duty run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        AtomicInteger holderPid = new AtomicInteger();
        AtomicReference<Map<String, Object>> endOfTheStop = new AtomicReference<>();
        ExecutorService executor = pool(1);

        // Act and Assert: the finish waits for the stop, then is refused.
        try {
            // The stop has ended the run and is not committed yet.
            Holder stop = hold(executor, () -> {
                holderPid.set(backendPid());
                stopDuty();
                endOfTheStop.set(run(runId));
            }, true);
            Future<AgentRunResponse> finish = executor.submit(
                    () -> agentRunService.finish(agent, UUID.fromString(runId), null));
            awaitSessionBlockedBy(holderPid.get());
            stop.end();
            assertRefused("SKL_AGW_019", finish);
        } finally {
            executor.shutdownNow();
        }

        // The run has the end the stop gave it, and no other.
        assertCancelledByTheStop(runId);
        assertEquals(endOfTheStop.get(), run(runId));
        assertEquals("STOPPED", storedDutyStatus());
    }

    @Test
    @DisplayName("A stop that arrives while the run is being finished waits, then stops the duty and keeps the success")
    void finishBeforeStop_stopSucceedsAndTheRunStaysSucceeded() throws Exception {
        // Arrange: the duty run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        AtomicInteger holderPid = new AtomicInteger();
        AtomicReference<Map<String, Object>> endOfTheFinish = new AtomicReference<>();
        ExecutorService executor = pool(1);

        // Act and Assert: the stop waits for the finish, then succeeds.
        try {
            // The finish has ended the run and is not committed yet.
            Holder finish = hold(executor, () -> {
                holderPid.set(backendPid());
                agentRunService.finish(agent, UUID.fromString(runId), null);
                endOfTheFinish.set(run(runId));
            }, true);
            Future<DutyDetailResponse> stop = executor.submit(this::stopDuty);
            awaitSessionBlockedBy(holderPid.get());
            finish.end();
            assertEquals(DutyStatus.STOPPED, stop.get(60, TimeUnit.SECONDS).status());
        } finally {
            executor.shutdownNow();
        }

        // The run has the end the finish gave it, and no other.
        assertEquals("SUCCEEDED", run(runId).get("state"));
        assertNull(run(runId).get("failure_reason"));
        assertEquals(endOfTheFinish.get(), run(runId));
        assertEquals("STOPPED", storedDutyStatus());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "finish | {}",
            "fail   | {\"reason\":\"VERIFICATION_FAILED\"}"
    })
    @DisplayName("After a stop, the session of the running run can neither finish nor fail it: 409 SKL_AGW_019")
    void endOfTheRunAfterTheStop_isRefused(String call, String body) throws Exception {
        // Arrange: the duty was stopped while its run was running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        stopDuty();
        Map<String, Object> endOfTheStop = run(runId);
        String machineToken = issueMachineToken(agentId);

        // Act: the agent's session reports the end of the run.
        ResultActions answer = mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/" + call), body));

        // Assert: the session is refused, and the run keeps the end the stop gave it.
        answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SKL_AGW_019"));
        assertEquals(endOfTheStop, run(runId));
        assertCancelledByTheStop(runId);
    }

    @Test
    @DisplayName("After a stop, a session cannot start the run that was queued: 409 SKL_AGW_017")
    void startOfTheRunAfterTheStop_isRefused() throws Exception {
        // Arrange: the duty was stopped while its run waited.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        stopDuty();
        Map<String, Object> endOfTheStop = run(runId);
        String machineToken = issueMachineToken(agentId);

        // Act: the agent's session asks to start the run.
        ResultActions answer = mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"),
                "{\"sessionId\":\"session-duty\"}"));

        // Assert: the session is refused, and the run keeps the end the stop gave it.
        answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SKL_AGW_017"));
        assertEquals(endOfTheStop, run(runId));
        assertCancelledByTheStop(runId);
    }

    @Test
    @DisplayName("A stop that arrives while the run is being started waits, then cancels the started run")
    void startBeforeStop_stopCancelsTheRunningRun() throws Exception {
        // Arrange: a duty run waits.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        AtomicInteger holderPid = new AtomicInteger();
        ExecutorService executor = pool(1);

        // Act and Assert: the stop waits for the start, then succeeds.
        try {
            // The start has made the run running and is not committed yet.
            Holder start = hold(executor, () -> {
                holderPid.set(backendPid());
                agentRunService.start(agent, UUID.fromString(runId), "session-duty", null, null);
            }, true);
            Future<DutyDetailResponse> stop = executor.submit(this::stopDuty);
            awaitSessionBlockedBy(holderPid.get());
            start.end();
            assertEquals(DutyStatus.STOPPED, stop.get(60, TimeUnit.SECONDS).status());
        } finally {
            executor.shutdownNow();
        }

        // The run was started by the session and then cancelled by the stop.
        assertCancelledByTheStop(runId);
        assertNotNull(run(runId).get("started_at"));
        assertEquals("session-duty", run(runId).get("session_id"));
        assertEquals("STOPPED", storedDutyStatus());
    }

    @Test
    @DisplayName("A start that arrives while the duty is being stopped waits, then answers SKL_AGW_017")
    void stopBeforeStart_startIsRefusedAndTheRunStaysCancelled() throws Exception {
        // Arrange: a duty run waits.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        AtomicInteger holderPid = new AtomicInteger();
        AtomicReference<Map<String, Object>> endOfTheStop = new AtomicReference<>();
        ExecutorService executor = pool(1);

        // Act and Assert: the start waits for the stop, then is refused.
        try {
            // The stop has cancelled the run and is not committed yet.
            Holder stop = hold(executor, () -> {
                holderPid.set(backendPid());
                stopDuty();
                endOfTheStop.set(run(runId));
            }, true);
            Future<AgentRun> start = executor.submit(
                    () -> agentRunService.start(agent, UUID.fromString(runId), "session-duty", null, null));
            awaitSessionBlockedBy(holderPid.get());
            stop.end();
            assertRefused("SKL_AGW_017", start);
        } finally {
            executor.shutdownNow();
        }

        // The run has the end the stop gave it, and no session ever held it.
        assertCancelledByTheStop(runId);
        assertEquals(endOfTheStop.get(), run(runId));
        assertNull(run(runId).get("started_at"));
        assertNull(run(runId).get("session_id"));
    }

    @Test
    @DisplayName("A stop that is rolled back leaves the duty active and its run open")
    void rolledBackStop_leavesTheDutyAndTheRun() {
        // Arrange: the duty run is running.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        String storedDuty = storedDutyRow();
        Map<String, Object> storedRun = run(runId);

        // Act: the transaction around the stop is rolled back after the stop has done its work.
        new TransactionTemplate(transactionManager).executeWithoutResult((TransactionStatus transaction) -> {
            stopDuty();
            assertEquals("CANCELLED", run(runId).get("state"));
            transaction.setRollbackOnly();
        });

        // Assert: neither the duty nor the run changed.
        assertEquals(storedDuty, storedDutyRow());
        assertEquals(storedRun, run(runId));
    }

    @Test
    @DisplayName("A stop leaves the runs of the agent's other duty and of its ticket as they are")
    void otherRunsOfTheAgent_stayAsTheyAre() throws Exception {
        // Arrange: the agent has a run of this duty, one of another duty and one of a ticket. The run of this duty was
        // never fired, so its end fires no other run of the agent.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        String otherDutyRunId = insertDutyRun(insertActiveDuty(agentId), agentId, AgentRunState.RUNNING);
        String ticketRunId = queuedBuildRun(agentId).runId();
        Map<String, Object> otherDutyRun = run(otherDutyRunId);
        Map<String, Object> ticketRun = run(ticketRunId);

        // Act: the admin stops the first duty.
        stopDuty();

        // Assert: only the run of the stopped duty ended.
        assertCancelledByTheStop(runId);
        assertEquals(otherDutyRun, run(otherDutyRunId));
        assertEquals(ticketRun, run(ticketRunId));
    }

    @Test
    @DisplayName("An agent stops no duty, even with an admin membership, and its run stays open")
    void agentHoldingAdmin_isRefusedAndTheRunStaysOpen() {
        // Arrange: the duty run is running, and the agent's membership is raised to admin.
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        jdbcTemplate.update("UPDATE shrine.organization_members SET role = "
                + "'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?::uuid", agentId);
        User agentAsAdmin = userRepository.findById(UUID.fromString(agentId)).orElseThrow();
        String storedDuty = storedDutyRow();
        Map<String, Object> storedRun = run(runId);

        // Act: the agent stops the duty.
        ForbiddenException refusal = assertThrows(ForbiddenException.class,
                () -> dutyService.stopDuty(agentAsAdmin, organizationId, dutyId));

        // Assert: the agent is refused, and neither the duty nor the run changed.
        assertEquals("AGT_SEC_002", refusal.getErrorCode());
        assertEquals(storedDuty, storedDutyRow());
        assertEquals(storedRun, run(runId));
    }

    @Test
    @DisplayName("A repeated stop cancels a run that is still open and changes nothing on the duty")
    void repeatedStop_cancelsTheLeftoverRunAndKeepsTheDuty() {
        // Arrange: the duty is stopped, and an open run of it is left over.
        stopDuty();
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
        String storedDuty = storedDutyRow();

        // Act: the admin stops the duty again.
        stopDuty();

        // Assert: the leftover run is cancelled, and no column of the duty changed.
        assertCancelledByTheStop(runId);
        assertEquals(storedDuty, storedDutyRow());
    }

    private DutyDetailResponse stopDuty() {
        return dutyService.stopDuty(admin, organizationId, dutyId);
    }

    private void assertCancelledByTheStop(String runId) {
        Map<String, Object> stored = run(runId);
        assertEquals("CANCELLED", stored.get("state"));
        assertEquals(DUTY_STOPPED, stored.get("failure_reason"));
        assertNotNull(stored.get("finished_at"));
    }

    // The call that waited must end in the given conflict, not in a deadlock or in success.
    private static void assertRefused(String errorCode, Future<?> call) {
        ExecutionException failure = assertThrows(ExecutionException.class, () -> call.get(60, TimeUnit.SECONDS));
        assertEquals(errorCode, assertInstanceOf(ConflictException.class, failure.getCause()).getErrorCode());
    }

    private String storedDutyStatus() {
        return jdbcTemplate.queryForObject("SELECT status::text FROM skills.duties WHERE id = ?", String.class, dutyId);
    }

    // Every column of the stored duty as one text, so any changed value shows.
    private String storedDutyRow() {
        return jdbcTemplate.queryForObject("SELECT d::text FROM skills.duties d WHERE d.id = ?", String.class, dutyId);
    }
}
