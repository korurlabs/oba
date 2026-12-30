package com.korur.oba.apps.skills.agentwork.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MvcResult;

// 2. Third-party
import org.awaitility.Awaitility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.service.AgentRunSweepServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.service.AgentRunSweepService;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The sweep of agent runs against the real application and database. The sweep runs on every
 * instance, so two sweeps can read the same stuck run at once: the first ends it and reports it on
 * the ticket, and the second changes nothing, because its update names the state it read. A
 * healthy run, fired a moment ago or running within its deadline on a ticket still assigned to its
 * agent, is left as it is. A time-out takes the ticket row before it ends the run, as a person's change
 * of the ticket does before it cancels the ticket's runs, so the two never hold a row the other waits for.
 */
class AgentRunSweepIT extends AbstractAgentRunIT {

    /** The text PostgreSQL gives a statement it ends to break a deadlock, as the log repeats it. */
    private static final String DEADLOCK_DETECTED = "deadlock detected";

    @Autowired
    private AgentRunSweepService agentRunSweepService;

    /**
     * Two sweeps that both read a run past its deadline as RUNNING end it once: the run is TIMED_OUT for
     * DEADLINE_PASSED and the ticket gets one comment, although sweeps run on every instance.
     */
    @Test
    void endOverdueRuns_twoSweepsOnOneOverdueRunAtOnce_endItAndReportItOnce() throws Exception {
        // Arrange
        String agentId = fireableAgent();
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'RUNNING'::skills_agent_run_state_enum, "
                + "started_at = now() - interval '2 hours', deadline_at = now() - interval '1 minute' "
                + "WHERE id = ?::uuid", runId);
        long commentsBefore = comments(ticketId);

        // Act
        sweepTwiceAtOnce(runId);

        // Assert
        Map<String, Object> run = run(runId);
        assertEquals("TIMED_OUT", run.get("state"));
        assertEquals("DEADLINE_PASSED", run.get("failure_reason"));
        assertEquals(1, comments(ticketId) - commentsBefore, "the time-out is reported on the ticket once");
    }

    /**
     * Purpose:
     * A transaction of the test holds the ticket row while a person's move of the ticket to DONE and the
     * sweep's time-out of the ticket's run both come to need it. The run is overdue only once a session waits
     * on the row, so no sweep can queue before that.
     *
     * Bigger picture:
     * PostgreSQL serves the waiters of a row in the order they queue, so the move normally goes first: it
     * cancels the run, and the time-out then finds the run ended. A background write of the application that
     * references the ticket can still be the first waiter, and the move and the sweep then queue behind it in
     * either order. Both orders are correct, because both sides take the ticket before the run. A time-out
     * that goes first ends the run and reports it on the ticket, and the move then finds no open run.
     *
     * A time-out that ended the run before it took the ticket would hold the run row the move needs while it
     * waits for the ticket the move holds. PostgreSQL ends one side of such a deadlock, the move with a 500 or
     * the sweep with an error that it logs and swallows, so the test also reads the log.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @author oba-agent-1
     * @since 2026-12-02
     * @updated 2026-12-22
     */
    @Test
    @DisplayName("A person's move to DONE and the time-out of the ticket's run both finish, and the run ends once")
    @ExtendWith(OutputCaptureExtension.class)
    void endOverdueRuns_whileAPersonMovesItsTicketToDone_bothFinishWithoutADeadlock(CapturedOutput output)
            throws Exception {
        // Arrange
        // An agent's run on its ticket was fired.
        String agentId = fireableAgent();
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        // The run is still within its deadline, so the application's own sweep cannot end it yet.
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'RUNNING'::skills_agent_run_state_enum, "
                + "started_at = now() - interval '2 hours', deadline_at = now() + interval '1 hour' "
                + "WHERE id = ?::uuid", runId);
        // No fire may still be under way, or it could wait on the ticket row too.
        awaitFireRoundsDone();
        ExecutorService executor = pool(2);
        AtomicInteger holderPid = new AtomicInteger();
        MvcResult update;

        // Act
        try {
            // Hold the ticket row, and note which session holds it.
            Holder ticketRow = hold(executor, () -> {
                holderPid.set(backendPid());
                jdbcTemplate.queryForList("SELECT id FROM kazan.tickets WHERE id = ?::uuid FOR UPDATE", ticketId);
            }, false);
            // The person's move comes first and waits for the row; the first waiter is normally the move.
            Future<MvcResult> moveToDone = executor.submit(() -> updateTicketStatus(ticketId, "DONE"));
            int firstWaiterPid = awaitSessionBlockedBy(holderPid.get());
            // Only now is the run overdue. Nobody holds the run row yet, so this update does not wait.
            jdbcTemplate.update("UPDATE skills.agent_runs SET deadline_at = now() - interval '1 minute' "
                    + "WHERE id = ?::uuid", runId);
            // The sweep finds the overdue run and queues behind the first waiter.
            Future<Integer> sweep = executor.submit(() -> agentRunSweepService.endOverdueRuns());
            awaitSessionBlockedBy(firstWaiterPid);
            // Free the row, and let both sides finish.
            ticketRow.end();
            update = moveToDone.get(60, TimeUnit.SECONDS);
            sweep.get(60, TimeUnit.SECONDS);
        } finally {
            // End the threads after a failure too, so none keeps the ticket row.
            executor.shutdownNow();
        }

        // Assert
        // The person's move succeeded.
        assertEquals(200, update.getResponse().getStatus(), update.getResponse().getContentAsString());
        assertEquals("DONE", ticketStatus(ticketId));
        // The run ended once, by the side that went first.
        assertRunEndedByTheMoveOrTheTimeOut(runId, ticketId, agentId);
        // Neither side was ended to break a deadlock; the sweep only logs its own failure.
        assertFalse(output.getAll().contains(DEADLOCK_DETECTED), "no statement ended as a deadlock");
        assertFalse(output.getAll().contains(AgentRunSweepServiceLogConstant.RUN_FAILED.replace("{}", runId)), "the sweep did not fail on the run");
    }

    /**
     * A transaction of the test starts the run, as a session's start does, and holds the run row until the
     * sweep, which read the run as QUEUED with its fires used up, waits on it. The sweep's end names only
     * QUEUED, so once the start commits it finds no run to end, and the run keeps running.
     */
    @Test
    void recoverFires_runStartsAfterTheSweepReadIt_keepsRunningAndIsNotReported() throws Exception {
        // Arrange
        String agentId = fireableAgent();
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        awaitFireRoundsDone();
        jdbcTemplate.update("UPDATE skills.agent_runs SET fire_count = 2, "
                + "fire_status = 'FIRED'::shrine_agent_routine_fire_status_enum, fired_at = now() - interval '1 day' "
                + "WHERE id = ?::uuid", runId);
        long commentsBefore = comments(ticketId);
        ExecutorService executor = pool(1);

        // Act
        try {
            Holder start = hold(executor, () -> jdbcTemplate.update("UPDATE skills.agent_runs "
                    + "SET state = 'RUNNING'::skills_agent_run_state_enum, started_at = now(), "
                    + "deadline_at = now() + interval '1 hour' WHERE id = ?::uuid", runId), true);
            Future<Integer> sweep = executor.submit(() -> agentRunSweepService.recoverFires());
            awaitBlockedSessions(1);
            start.end();
            sweep.get(60, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        // Assert
        Map<String, Object> run = run(runId);
        assertEquals("RUNNING", run.get("state"));
        assertNull(run.get("failure_reason"));
        assertEquals(0, comments(ticketId) - commentsBefore, "a run that started is not reported as lost");
    }

    /**
     * A run fired a moment ago and a run running within its deadline are left exactly as stored by the fire recovery,
     * the overdue sweep and the orphan sweep, and the running run has no finish time.
     */
    @Test
    void sweep_runFiredJustNowAndRunWithinItsDeadline_leavesBothAsTheyAre() throws Exception {
        // Arrange
        String queuedAgentId = fireableAgent();
        String queuedTicketId = createTicket(queuedAgentId);
        String queuedRunId = runIdOf(queuedTicketId, queuedAgentId);
        awaitFired(queuedRunId);
        String runningAgentId = fireableAgent();
        String runningTicketId = createTicket(runningAgentId);
        String runningRunId = runIdOf(runningTicketId, runningAgentId);
        awaitFired(runningRunId);
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'RUNNING'::skills_agent_run_state_enum, "
                + "started_at = now(), deadline_at = now() + interval '1 hour' WHERE id = ?::uuid", runningRunId);
        Map<String, Object> queuedBefore = run(queuedRunId);
        Map<String, Object> runningBefore = run(runningRunId);

        // Act
        agentRunSweepService.recoverFires();
        agentRunSweepService.endOverdueRuns();
        agentRunSweepService.cancelOrphanRuns();

        // Assert
        assertEquals(queuedBefore, run(queuedRunId));
        assertEquals(runningBefore, run(runningRunId));
        assertNull(run(runningRunId).get("finished_at"));
    }

    @Test
    @DisplayName("A QUEUED and a RUNNING duty run are left as they are by the orphan sweep, although neither has a "
            + "ticket")
    void openDutyRuns_areNotCancelledAsOrphans() throws Exception {
        // Arrange
        // An agent has a queued run of one duty and a running run of another.
        String agentId = fireableAgent();
        String queuedRunId = insertDutyRun(agentId, AgentRunState.QUEUED);
        String runningRunId = insertDutyRun(agentId, AgentRunState.RUNNING);
        // Note both runs as stored before the sweep.
        Map<String, Object> queuedBefore = run(queuedRunId);
        Map<String, Object> runningBefore = run(runningRunId);

        // Act: the sweep looks for runs whose ticket no longer wants them.
        agentRunSweepService.cancelOrphanRuns();

        // Assert: both runs are still stored as before.
        assertEquals(queuedBefore, run(queuedRunId));
        assertEquals(runningBefore, run(runningRunId));
    }

    @Test
    @DisplayName("A duty run past its deadline ends as TIMED_OUT, although it has no ticket to report the end on")
    void overdueDutyRun_endsAsTimedOut() throws Exception {
        // Arrange
        // A duty run of an agent is running, and its deadline passed a minute ago.
        String runId = insertDutyRun(fireableAgent(), AgentRunState.RUNNING);
        jdbcTemplate.update("UPDATE skills.agent_runs SET started_at = now() - interval '3 hours', "
                + "deadline_at = now() - interval '1 minute' WHERE id = ?::uuid", runId);

        // Act: the sweep ends the overdue runs.
        agentRunSweepService.endOverdueRuns();

        // Assert: the run timed out for its deadline and has an end time.
        Map<String, Object> run = run(runId);
        assertEquals("TIMED_OUT", run.get("state"));
        assertEquals("DEADLINE_PASSED", run.get("failure_reason"));
        assertNotNull(run.get("finished_at"));
    }

    @Test
    @DisplayName("A fired duty run that never starts is fired once more, then fails as lost and blocks no new run of "
            + "its duty")
    void firedDutyRunThatNeverStarts_isFiredAgainThenFailsAsLost() throws Exception {
        // Arrange
        // An active duty of a fireable agent has a queued run that was fired once, longer ago than a start may take.
        String agentId = fireableAgent();
        UUID dutyId = insertActiveDuty(agentId);
        String runId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        jdbcTemplate.update("UPDATE skills.agent_runs SET fire_count = 1, "
                + "fire_status = 'FIRED'::shrine_agent_routine_fire_status_enum, "
                + "fired_at = now() - interval '16 minutes' WHERE id = ?::uuid", runId);

        // Act: the sweep recovers the fire, and the run is fired a second time.
        agentRunSweepService.recoverFires();
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            Map<String, Object> refired = run(runId);
            assertEquals(2, ((Number) refired.get("fire_count")).intValue(), "the run is fired a second time");
            assertEquals("FIRED", refired.get("fire_status"), "the second fire is recorded");
        });
        String stateAfterTheSecondFire = (String) run(runId).get("state");
        // The session of the second fire does not start the run in time either.
        jdbcTemplate.update("UPDATE skills.agent_runs SET fired_at = now() - interval '16 minutes' WHERE id = ?::uuid",
                runId);
        agentRunSweepService.recoverFires();

        // Assert
        // The run waited after its second fire and failed only once that fire had expired too.
        assertEquals("QUEUED", stateAfterTheSecondFire);
        Awaitility.await().atMost(Duration.ofSeconds(15))
                .untilAsserted(() -> assertEquals("FAILED", run(runId).get("state")));
        Map<String, Object> lost = run(runId);
        assertEquals("FIRE_LOST", lost.get("failure_reason"));
        assertNotNull(lost.get("finished_at"));
        // The duty takes a new run, which the one open run per duty would refuse while the lost run was open.
        String nextRunId = insertDutyRun(dutyId, agentId, AgentRunState.QUEUED);
        assertEquals("QUEUED", run(nextRunId).get("state"));
    }

    /**
     * Holds the run's row lock in a transaction of the test, starts two sweeps of overdue runs,
     * waits until both wait on the lock, and releases it, so both sweeps read the run as RUNNING
     * before either ends it.
     */
    private void sweepTwiceAtOnce(String runId) throws Exception {
        ExecutorService executor = pool(2);
        try {
            Holder rowLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM skills.agent_runs WHERE id = ?::uuid FOR UPDATE", runId), true);
            List<Future<Integer>> sweeps = startAll(executor, List.<Callable<Integer>>of(
                    () -> agentRunSweepService.endOverdueRuns(),
                    () -> agentRunSweepService.endOverdueRuns()));
            awaitBlockedSessions(2);
            rowLock.end();
            for (Future<Integer> sweep : sweeps) {
                sweep.get(60, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Purpose:
     * Checks that the state, the reason and the ticket's time-out comments all tell of the same end.
     *
     * Bigger picture:
     * Either side may end the run first, but a mix of the two would mean that both ended it. Only the
     * agent's time-out comments are counted, so another comment on the ticket does not change the outcome.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param runId    the run both sides wanted to end
     * @param ticketId the ticket of the run
     * @param agentId  the agent of the run, who signs the time-out comment
     */
    private void assertRunEndedByTheMoveOrTheTimeOut(String runId, String ticketId, String agentId) {
        Map<String, Object> run = run(runId);
        long timeOutComments = agentCommentsContaining(ticketId, agentId, "timed out");
        if ("CANCELLED".equals(run.get("state"))) {
            // The move went first, so the time-out found the run ended and reported nothing.
            assertEquals("TICKET_DONE", run.get("failure_reason"));
            assertEquals(0L, timeOutComments, "a cancelled run is not reported as timed out");
        } else {
            // The time-out went first, so it is reported once and the move found no open run to cancel.
            assertEquals("TIMED_OUT", run.get("state"));
            assertEquals("DEADLINE_PASSED", run.get("failure_reason"));
            assertEquals(1L, timeOutComments, "the time-out is reported on the ticket once");
        }
    }

    private long comments(String ticketId) {
        return count("SELECT count(*) FROM kazan.comments WHERE ticket_id = ?::uuid", ticketId);
    }
}
