package com.korur.oba.apps.kazan.agentrun.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

// 2. Third-party
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.service.AgentRunSweepService;
import com.korur.oba.apps.kazan.agentrun.support.AbstractAgentRunIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The sweep of agent runs against the real application and database. The sweep runs on every
 * instance, so two sweeps can read the same stuck run at once: the first ends it and reports it on
 * the ticket, and the second changes nothing, because its update names the state it read. A
 * healthy run, fired a moment ago or running within its deadline on a ticket still assigned to its
 * agent, is left as it is. A time-out takes the ticket row before it ends the run, as a person's change
 * of the ticket does before it cancels the ticket's runs, so the two never hold a row the other waits for.
 */
class AgentRunSweepIT extends AbstractAgentRunIT {

    @Autowired
    private AgentRunSweepService agentRunSweepService;

    @Test
    void endOverdueRuns_twoSweepsOnOneOverdueRunAtOnce_endItAndReportItOnce() throws Exception {
        // Arrange
        String agentId = fireableAgent();
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        jdbcTemplate.update("UPDATE kazan.ticket_agent_runs SET state = 'RUNNING'::kazan_ticket_agent_run_state_enum, "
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
     * A transaction of the test holds the ticket row until the sweep's time-out and a person's move of the
     * ticket to DONE both wait on it. Whichever goes first, the other waits for its commit: a time-out that
     * goes first ends the run TIMED_OUT and the move then finds no open run; a move that goes first cancels
     * the run and the time-out finds it ended. A deadlock would end one of them with a lock failure instead,
     * which the person sees as 500.
     */
    @Test
    void endOverdueRuns_whileAPersonMovesItsTicketToDone_bothFinishWithoutADeadlock() throws Exception {
        // Arrange
        String agentId = fireableAgent();
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        jdbcTemplate.update("UPDATE kazan.ticket_agent_runs SET state = 'RUNNING'::kazan_ticket_agent_run_state_enum, "
                + "started_at = now() - interval '2 hours', deadline_at = now() - interval '1 minute' "
                + "WHERE id = ?::uuid", runId);
        awaitFireRoundsDone();
        ExecutorService executor = pool(2);
        MvcResult update;

        // Act
        try {
            Holder ticketRow = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT id FROM kazan.tickets WHERE id = ?::uuid FOR UPDATE", ticketId), false);
            Future<Integer> sweep = executor.submit(() -> agentRunSweepService.endOverdueRuns());
            Future<MvcResult> moveToDone = executor.submit(() -> updateTicket(ticketId, "{\"status\":\"DONE\"}"));
            awaitBlockedSessions(2);
            ticketRow.end();
            sweep.get(60, TimeUnit.SECONDS);
            update = moveToDone.get(60, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        // Assert
        assertEquals(200, update.getResponse().getStatus(), update.getResponse().getContentAsString());
        assertEquals("DONE", ticketStatus(ticketId));
        Object state = run(runId).get("state");
        assertTrue(List.of("TIMED_OUT", "CANCELLED").contains(state), "the run ended once, as " + state);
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
        jdbcTemplate.update("UPDATE kazan.ticket_agent_runs SET fire_count = 2, "
                + "fire_status = 'FIRED'::shrine_agent_routine_fire_status_enum, fired_at = now() - interval '1 day' "
                + "WHERE id = ?::uuid", runId);
        long commentsBefore = comments(ticketId);
        ExecutorService executor = pool(1);

        // Act
        try {
            Holder start = hold(executor, () -> jdbcTemplate.update("UPDATE kazan.ticket_agent_runs "
                    + "SET state = 'RUNNING'::kazan_ticket_agent_run_state_enum, started_at = now(), "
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
        jdbcTemplate.update("UPDATE kazan.ticket_agent_runs SET state = 'RUNNING'::kazan_ticket_agent_run_state_enum, "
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
                    "SELECT id FROM kazan.ticket_agent_runs WHERE id = ?::uuid FOR UPDATE", runId), true);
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
