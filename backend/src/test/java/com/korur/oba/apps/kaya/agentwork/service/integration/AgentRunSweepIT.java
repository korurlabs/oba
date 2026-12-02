package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MvcResult;

// 2. Third-party
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentRunSweepServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunSweepService;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        jdbcTemplate.update("UPDATE kaya.agent_runs SET state = 'RUNNING'::kaya_agent_run_state_enum, "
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
     * A transaction of the test holds the ticket row. A person's move of the ticket to DONE waits on it
     * first, then the sweep's time-out of the ticket's overdue run waits behind the move. Once the row is
     * free, the move takes it, cancels the run and commits, and the time-out then finds the run ended. A
     * time-out that ended the run before it took the ticket would end it TIMED_OUT under the waiting move,
     * or hold the run row the move needs while it waits for the ticket the move holds. PostgreSQL ends one
     * side of such a deadlock, the move with a 500 or the sweep with an error that it logs and swallows,
     * so the test also reads the log.
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void endOverdueRuns_whileAPersonMovesItsTicketToDone_bothFinishWithoutADeadlock(CapturedOutput output)
            throws Exception {
        // Arrange
        String agentId = fireableAgent();
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        jdbcTemplate.update("UPDATE kaya.agent_runs SET state = 'RUNNING'::kaya_agent_run_state_enum, "
                + "started_at = now() - interval '2 hours', deadline_at = now() - interval '1 minute' "
                + "WHERE id = ?::uuid", runId);
        awaitFireRoundsDone();
        ExecutorService executor = pool(2);
        MvcResult update;

        // Act
        try {
            Holder ticketRow = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM kazan.tickets WHERE id = ?::uuid FOR UPDATE", ticketId), false);
            Future<MvcResult> moveToDone = executor.submit(() -> updateTicket(ticketId, "{\"status\":\"DONE\"}"));
            awaitBlockedSessions(1);
            Future<Integer> sweep = executor.submit(() -> agentRunSweepService.endOverdueRuns());
            awaitBlockedSessions(2);
            ticketRow.end();
            update = moveToDone.get(60, TimeUnit.SECONDS);
            sweep.get(60, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        // Assert
        assertEquals(200, update.getResponse().getStatus(), update.getResponse().getContentAsString());
        assertEquals("DONE", ticketStatus(ticketId));
        assertEquals("CANCELLED", run(runId).get("state"), "the move went first and cancelled the run");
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
        jdbcTemplate.update("UPDATE kaya.agent_runs SET fire_count = 2, "
                + "fire_status = 'FIRED'::shrine_agent_routine_fire_status_enum, fired_at = now() - interval '1 day' "
                + "WHERE id = ?::uuid", runId);
        long commentsBefore = comments(ticketId);
        ExecutorService executor = pool(1);

        // Act
        try {
            Holder start = hold(executor, () -> jdbcTemplate.update("UPDATE kaya.agent_runs "
                    + "SET state = 'RUNNING'::kaya_agent_run_state_enum, started_at = now(), "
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
        jdbcTemplate.update("UPDATE kaya.agent_runs SET state = 'RUNNING'::kaya_agent_run_state_enum, "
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

    /**
     * Holds the run's row lock in a transaction of the test, starts two sweeps of overdue runs,
     * waits until both wait on the lock, and releases it, so both sweeps read the run as RUNNING
     * before either ends it.
     */
    private void sweepTwiceAtOnce(String runId) throws Exception {
        ExecutorService executor = pool(2);
        try {
            Holder rowLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM kaya.agent_runs WHERE id = ?::uuid FOR UPDATE", runId), true);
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

    private long comments(String ticketId) {
        return count("SELECT count(*) FROM kazan.comments WHERE ticket_id = ?::uuid", ticketId);
    }
}
