package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.agentwork.support.AgentTicketFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * Queuing a PLAN run inside a person's ticket change, on the real database. At most one run of a ticket
 * is open: a second assignment that slips past the service's check meets the partial unique index, and is
 * refused with the same 409 KAY_AGW_016 as the check, its whole ticket change rolled back. A ticket that
 * created three PLAN runs within 24 hours is refused a fourth with 429 GEN_API_004 and a Retry-After, and
 * stays as it was.
 *
 * The parallel run is stored by a transaction of the test that stays open while the assignments read the
 * ticket and check for an open run, so they reach the store before anything is committed. Which of them
 * stores first is left to the database.
 */
class AgentRunEnqueueIT extends AbstractAgentRunIT {

    private String agentId;
    private String ticketId;

    @BeforeEach
    void setUpTicket() throws Exception {
        agentId = fireableAgent();
        ticketId = createTicket(personId());
        AgentTicketFixture.copyOf(jdbcTemplate, UUID.fromString(ticketId));
    }

    /**
     * A run of another agent is stored while the assignment checks the ticket, and committed once the
     * assignment's store waits on it. The store then fails on the unique index, which answers the same 409
     * as the check.
     */
    @Test
    void assign_runOfAnotherAgentStoredMeanwhile_answers409RunOpenFromTheIndexAndRollsTheChangeBack()
            throws Exception {
        String otherAgentId = fireableAgent();
        ExecutorService executor = pool(1);
        MvcResult result;
        try {
            Holder parallelRun = hold(executor, () -> insertQueuedRun(otherAgentId), true);
            Future<MvcResult> assignment = executor.submit(() -> updateTicket(ticketId,
                    "{\"title\":\"Changed\",\"assigneeIds\":" + jsonIds(personId(), agentId) + "}"));
            awaitBlockedSessions(1);
            parallelRun.end();
            result = assignment.get(60, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertEquals(409, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertEquals("KAY_AGW_016", read(result, "$.error.code"));
        assertEquals(ticketId, read(result, "$.error.errorValues.ticketId"));
        assertTicketUnchanged();
        assertEquals(0L, runsOfAgent(agentId));
        assertEquals(1L, openRuns());
    }

    /**
     * Two people assign two agents to one ticket at once. Both pass the check for an open run while a
     * transaction of the test holds a pending run of the ticket; it is rolled back, and the two stores
     * then race on the unique index. One assignment stores its run and is saved, the other is refused
     * with 409 and leaves no trace.
     *
     * The ticket starts without assignees. An update replaces the whole list, so two updates that both
     * keep an assignee would first meet on that assignee's row, which the ticket service answers with its
     * own conflict before either reaches the run.
     */
    @Test
    void assign_twoAgentsToOneTicketAtOnce_storesOneRunAndRefusesTheOtherWith409() throws Exception {
        ticketId = createTicket();
        AgentTicketFixture.copyOf(jdbcTemplate, UUID.fromString(ticketId));
        String secondAgentId = fireableAgent();
        String pendingAgentId = fireableAgent();
        ExecutorService executor = pool(2);
        List<MvcResult> results = new ArrayList<>();
        try {
            Holder pendingRun = hold(executor, () -> insertQueuedRun(pendingAgentId), false);
            List<Future<MvcResult>> assignments = startAll(executor, List.<Callable<MvcResult>>of(
                    () -> assign(ticketId, agentId),
                    () -> assign(ticketId, secondAgentId)));
            awaitBlockedSessions(2);
            pendingRun.end();
            for (Future<MvcResult> assignment : assignments) {
                results.add(assignment.get(60, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }

        List<Integer> statuses = results.stream().map((MvcResult result) -> result.getResponse().getStatus()).toList();
        assertTrue(statuses.contains(200) && statuses.contains(409), "one 200 and one 409: " + statuses);
        MvcResult refused = results.get(statuses.indexOf(409));
        assertEquals("KAY_AGW_016", read(refused, "$.error.code"));
        String winner = statuses.get(0) == 200 ? agentId : secondAgentId;
        String loser = winner.equals(agentId) ? secondAgentId : agentId;
        assertEquals(1L, openRuns());
        assertEquals(1L, runsOfAgent(winner));
        assertEquals(0L, runsOfAgent(loser));
        assertEquals(List.of(winner), assigneesOf(ticketId), "the refused assignment is rolled back");
        verify(anthropicRoutineClient, timeout(10_000)).fire(anyString(), anyString(), anyString());
        awaitFired(runIdOf(ticketId, winner));
    }

    /**
     * A ticket reassigned in a loop: each assignment queues a PLAN run and fires it, each removal cancels
     * it. The fourth assignment within 24 hours is refused; the wait is until the first run leaves the
     * window, a little under a day.
     */
    @Test
    void assign_afterThreePlanRunsWithin24Hours_answers429WithRetryAfterAndLeavesTheTicketUnchanged()
            throws Exception {
        for (int round = 1; round <= 3; round++) {
            assertEquals(200, assign(ticketId, personId(), agentId).getResponse().getStatus());
            String runId = jdbcTemplate.queryForObject("SELECT id::text FROM kaya.agent_runs "
                    + "WHERE ticket_id = ?::uuid AND state = 'QUEUED'", String.class, ticketId);
            awaitFired(runId);
            assertEquals(200, assign(ticketId, personId()).getResponse().getStatus());
            assertEquals("CANCELLED", run(runId).get("state"));
        }

        MvcResult result = updateTicket(ticketId,
                "{\"title\":\"Changed\",\"assigneeIds\":" + jsonIds(personId(), agentId) + "}");

        assertEquals(429, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertEquals("GEN_API_004", read(result, "$.error.code"));
        assertEquals("3", read(result, "$.error.errorValues.planRunsPerDay"));
        String retryAfter = result.getResponse().getHeader(HttpHeaders.RETRY_AFTER);
        assertNotNull(retryAfter, "a refusal that lifts with time names the wait");
        long seconds = Long.parseLong(retryAfter);
        assertTrue(seconds > 23 * 3600 && seconds <= 24 * 3600, "the wait is until the first run is a day old: "
                + seconds);
        assertTicketUnchanged();
        assertEquals(3L, runsOfAgent(agentId));
        assertEquals(0L, openRuns());
    }

    /** Stores a QUEUED PLAN run of the ticket in the caller's transaction, as a parallel assignment would. */
    private void insertQueuedRun(String runAgentId) {
        jdbcTemplate.update("""
                INSERT INTO kaya.agent_runs (kind, organization_id, ticket_id, agent_user_id, agent_owner_user_id)
                VALUES ('PLAN'::kaya_agent_run_kind_enum, ?::uuid, ?::uuid, ?::uuid, ?::uuid)
                """, tenant.id(), ticketId, runAgentId, ownerUserId(tenant));
    }

    private void assertTicketUnchanged() {
        assertEquals(TITLE, jdbcTemplate.queryForObject("SELECT title FROM kazan.tickets WHERE id = ?::uuid",
                String.class, ticketId));
        assertEquals(List.of(personId()), assigneesOf(ticketId));
        assertEquals("TODO", ticketStatus(ticketId));
    }

    private List<String> assigneesOf(String id) {
        return jdbcTemplate.queryForList("SELECT user_id::text FROM kazan.ticket_assignees WHERE ticket_id = ?::uuid "
                + "AND deleted = false", String.class, id);
    }

    private long runsOfAgent(String runAgentId) {
        return count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid AND agent_user_id = ?::uuid",
                ticketId, runAgentId);
    }

    private long openRuns() {
        return count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid "
                + "AND state IN ('QUEUED', 'RUNNING')", ticketId);
    }
}
