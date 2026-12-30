package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A person's retry and cancel of an agent's run on a ticket, over HTTP. A run spends its owner's session
 * usage and acts on the repository, so only a person controls it: an agent's credentials are refused
 * before any handler, even on its own run, its agent token with 403 AGT_SEC_002 as on all of Skills' web
 * API and its machine token, which opens only the machine routes, with 401 SKL_SEC_003, and nothing is
 * queued or ended for it.
 *
 * A retry queues the kind that failed again: a BUILD on the plan a person approved. A cancel ends the open
 * run as CANCELLED and keeps the ticket's status; a run that has ended keeps its end.
 *
 * Sessions start and end their runs over HTTP with the agent's machine token, so each test walks the run
 * the way a session and a person do.
 */
class TicketAgentRunControllerIT extends AbstractAgentRunIT {

    private String agentId;
    private String agentToken;
    private String machineToken;

    @BeforeEach
    void setUpAgent() throws Exception {
        agentId = fireableAgent();
        agentToken = issueToken(tenant, agentId);
        machineToken = issueMachineToken(agentId);
    }

    private String runsOf(String ticketId) {
        return ticketRunsPath(ticketId);
    }

    private void startAsAgent(String runId) throws Exception {
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"), "{\"sessionId\":\"session\"}"))
                .andExpect(status().isOk());
    }

    private void failAsAgent(String runId) throws Exception {
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/fail"),
                        "{\"reason\":\"VERIFICATION_FAILED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("FAILED"));
    }

    private long runCount(String ticketId) {
        return count("SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?::uuid", ticketId);
    }

    /**
     * The agent's own credentials are refused a retry on its ticket, the agent token with 403 AGT_SEC_002 and the
     * machine token with 401 SKL_SEC_003, and the ticket keeps its single run, since only a person controls a run.
     */
    @Test
    void retryRun_agentsOwnCredentials_areRefusedAndQueueNothing() throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);

        assertRefusedToAgentCredentials(agentToken, machineToken, () -> post(runsOf(ticketId) + "/retry"), null);

        assertEquals(1L, runCount(ticketId));
    }

    /**
     * The agent's own credentials are refused a cancel of its own fired run, the agent token with 403 AGT_SEC_002 and
     * the machine token with 401 SKL_SEC_003, and the run stays QUEUED.
     */
    @Test
    void cancelRun_agentsOwnCredentials_areRefusedAndKeepTheRunOpen() throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);

        assertRefusedToAgentCredentials(agentToken, machineToken,
                () -> post(runsOf(ticketId) + "/" + runId + "/cancel"), null);

        assertEquals("QUEUED", run(runId).get("state"));
    }

    /**
     * After a BUILD run on an approved plan fails and moves its ticket back to TODO, the OWNER's retry creates a new
     * QUEUED BUILD run (201) of the same agent on the same plan, stored with the agent's owner. The failed run keeps
     * its FAILED end, and the new run is fired.
     */
    @Test
    void retryRun_failedBuild_queuesABuildOnTheApprovedPlanAndFiresIt() throws Exception {
        BuildRun build = queuedBuildRun(agentId);
        startAsAgent(build.runId());
        failAsAgent(build.runId());
        assertEquals("TODO", ticketStatus(build.ticketId()), "a failed run moves its ticket back to TODO");

        String retriedRunId = read(mockMvc.perform(in(tenant, post(runsOf(build.ticketId()) + "/retry"),
                        ownerJwt(tenant), null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("BUILD"))
                .andExpect(jsonPath("$.data.state").value("QUEUED"))
                .andExpect(jsonPath("$.data.planId").value(build.planId()))
                .andExpect(jsonPath("$.data.agentUserId").value(agentId))
                .andReturn(), "$.data.id");

        assertNotEquals(build.runId(), retriedRunId);
        Map<String, Object> retried = jdbcTemplate.queryForMap("SELECT kind::text AS kind, state::text AS state, "
                + "plan_id::text AS plan_id, agent_owner_user_id::text AS owner FROM skills.agent_runs "
                + "WHERE id = ?::uuid", retriedRunId);
        assertEquals(Map.of("kind", "BUILD", "state", "QUEUED", "plan_id", build.planId(), "owner",
                ownerUserId(tenant)), retried);
        assertEquals("FAILED", run(build.runId()).get("state"), "the failed run keeps its end");
        awaitFired(retriedRunId);
    }

    /**
     * The OWNER's cancel of a run a session has started ends it as CANCELLED with the reason CANCELLED_BY_USER, in the
     * answer and in the stored row with a finish time, and the ticket stays IN_PROGRESS.
     */
    @Test
    void cancelRun_runningRun_endsItCancelledByUserAndKeepsTheTicketStatus() throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        startAsAgent(runId);

        mockMvc.perform(in(tenant, post(runsOf(ticketId) + "/" + runId + "/cancel"), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(runId))
                .andExpect(jsonPath("$.data.state").value("CANCELLED"))
                .andExpect(jsonPath("$.data.failureReason").value("CANCELLED_BY_USER"));

        Map<String, Object> stored = run(runId);
        assertEquals("CANCELLED", stored.get("state"));
        assertEquals("CANCELLED_BY_USER", stored.get("failure_reason"));
        assertNotNull(stored.get("finished_at"));
        assertEquals("IN_PROGRESS", ticketStatus(ticketId));
    }

    /**
     * A cancel of a run that has already FAILED answers 409 SKL_AGW_019 and leaves the stored run exactly as it ended.
     */
    @Test
    void cancelRun_runEndedAlready_answers409NotRunningAndChangesNothing() throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        startAsAgent(runId);
        failAsAgent(runId);
        Map<String, Object> ended = run(runId);

        mockMvc.perform(in(tenant, post(runsOf(ticketId) + "/" + runId + "/cancel"), ownerJwt(tenant), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_019"));

        assertEquals(ended, run(runId));
        assertEquals("FAILED", ended.get("state"));
    }
}
