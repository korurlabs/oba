package com.korur.oba.apps.kazan.agentrun.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Duration;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.service.AgentRunSweepService;
import com.korur.oba.apps.kazan.agentrun.support.AbstractAgentRunIT;
import com.korur.oba.shrine.agent.constant.AgentConstant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TicketAgentWorkControllerIT extends AbstractAgentRunIT {

    private static final String AGENT_ACTION_REFUSED = "AGT_SEC_002";
    private static final String SHARED_DIRECTORY = "backend/src/";

    @Autowired
    private AgentRunSweepService agentRunSweepService;

    private String agentId;
    private String token;

    @BeforeEach
    void setUpAgent() throws Exception {
        agentId = fireableAgent();
        token = issueToken(tenant, agentId);
    }

    private String ticketPath(String ticketId) {
        return "/kazan/boards/" + boardId + "/tickets/" + ticketId;
    }

    private String decisionPath(String ticketId, String planId) {
        return ticketPath(ticketId) + "/agent-plans/" + planId + "/decision";
    }

    private static String decision(int versionNumber, String decision, String comment) {
        String commentField = comment == null ? "" : ",\"comment\":\"" + comment + "\"";
        return "{\"versionNumber\":" + versionNumber + ",\"decision\":\"" + decision + "\"" + commentField + "}";
    }

    /**
     * A TODO ticket of the agent whose first PLAN run a person cancelled, so the ticket has no open run.
     */
    private String ticketWithEndedPlanRun() throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/agent-runs/" + runId + "/cancel"), ownerJwt(tenant),
                        null))
                .andExpect(status().isOk());
        return ticketId;
    }

    /** A PROPOSED plan version of the ticket in the approval repository, written by the ticket's plan run. */
    private String proposedPlan(String ticketId, int versionNumber, String... fileScope) {
        String runId = jdbcTemplate.queryForObject("""
                SELECT id::text FROM kazan.ticket_agent_runs WHERE ticket_id = ?::uuid
                ORDER BY created_at ASC LIMIT 1
                """, String.class, ticketId);
        return jdbcTemplate.queryForObject("""
                INSERT INTO kazan.ticket_agent_plans (organization_id, ticket_id, agent_user_id, run_id, version_number,
                                                      repository_full_name, content, content_sha256, ticket_sha256,
                                                      file_scope)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, 'plan', ?, ?, ?::text[])
                RETURNING id::text
                """, String.class, tenant.id(), ticketId, agentId, runId, versionNumber, APPROVAL_REPOSITORY,
                "a".repeat(64), "b".repeat(64), "{" + String.join(",", fileScope) + "}");
    }

    private Map<String, Object> plan(String planId) {
        return jdbcTemplate.queryForMap("SELECT state::text AS state, decided_by_user_id::text AS decided_by, "
                + "decision_comment FROM kazan.ticket_agent_plans WHERE id = ?::uuid", planId);
    }

    private long runsOfKind(String ticketId, String kind) {
        return count("SELECT count(*) FROM kazan.ticket_agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = ?::kazan_ticket_agent_run_kind_enum", ticketId, kind);
    }

    private void awaitRunsOfKind(String ticketId, String kind, long expected) {
        Awaitility.await().atMost(Duration.ofSeconds(15)).until(() -> runsOfKind(ticketId, kind) == expected);
    }

    private void assertStillProposed(String planId) {
        Map<String, Object> stored = plan(planId);
        assertEquals("PROPOSED", stored.get("state"));
        assertNull(stored.get("decided_by"));
    }

    // ---------- decision ----------

    @Test
    void decidePlan_ownerApprovesNewestVersion_storesTheDecisionAndQueuesABuildOnThePlan() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/");

        mockMvc.perform(in(tenant, post(decisionPath(ticketId, planId)), ownerJwt(tenant),
                        decision(1, "APPROVE", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(planId))
                .andExpect(jsonPath("$.data.state").value("APPROVED"));

        assertEquals(ownerUserId(tenant), plan(planId).get("decided_by"));
        awaitRunsOfKind(ticketId, "BUILD", 1L);
        assertEquals(1L, count("SELECT count(*) FROM kazan.ticket_agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = 'BUILD' AND plan_id = ?::uuid AND waiting_for_ticket_id IS NULL", ticketId, planId));
    }

    @Test
    void decidePlan_rejectWithComment_queuesANewPlanRunAndKeepsTheComment() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/");

        mockMvc.perform(in(tenant, post(decisionPath(ticketId, planId)), ownerJwt(tenant),
                        decision(1, "REJECT", "Keep the public signature.")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("REJECTED"));

        assertEquals("Keep the public signature.", plan(planId).get("decision_comment"));
        awaitRunsOfKind(ticketId, "PLAN", 2L);
    }

    @Test
    void decidePlan_rejectWithoutComment_answers422AndLeavesThePlanUnchanged() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/");

        mockMvc.perform(in(tenant, post(decisionPath(ticketId, planId)), ownerJwt(tenant),
                        decision(1, "REJECT", "  ")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_081"));

        assertStillProposed(planId);
    }

    @Test
    void decidePlan_olderVersion_answers409AndLeavesThePlanUnchanged() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String olderPlanId = proposedPlan(ticketId, 1, "frontend/");
        proposedPlan(ticketId, 2, "frontend/");

        mockMvc.perform(in(tenant, post(decisionPath(ticketId, olderPlanId)), ownerJwt(tenant),
                        decision(1, "APPROVE", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_039"));

        assertStillProposed(olderPlanId);
    }

    @Test
    void decidePlan_agentsOwnToken_answers403AgentActionRefusedAndLeavesThePlanUnchanged() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/");

        mockMvc.perform(asAgent(token, post(decisionPath(ticketId, planId)), decision(1, "APPROVE", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value(AgentConstant.ACTION_AGENT_PLAN_DECIDE));

        assertStillProposed(planId);
        assertEquals(0L, runsOfKind(ticketId, "BUILD"));
    }

    @Test
    void decidePlan_memberWhoIsNoAdmin_answers403IncorrectRoleAndLeavesThePlanUnchanged() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/");

        mockMvc.perform(in(tenant, post(decisionPath(ticketId, planId)), jwtOf(tenant.member().getUser()),
                        decision(1, "APPROVE", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"));

        assertStillProposed(planId);
    }

    // Two builds on the same files would leave the conflict to a person at review.
    @Test
    void decidePlan_anotherTicketBuildsOnTheSameFiles_buildWaitsUntilThatBuildEndsWithoutAPullRequest()
            throws Exception {
        // The other build is stored after this ticket's plan run ended, so its queued build never takes the
        // agent's slot before that plan run was fired.
        String ticketId = ticketWithEndedPlanRun();
        BuildRun other = queuedBuildRun(agentId);
        jdbcTemplate.update("UPDATE kazan.ticket_agent_plans SET file_scope = ?::text[] WHERE id = ?::uuid",
                "{" + SHARED_DIRECTORY + "}", other.planId());
        String planId = proposedPlan(ticketId, 1, "backend/src/main/App.java", "README.md");

        mockMvc.perform(in(tenant, post(decisionPath(ticketId, planId)), ownerJwt(tenant),
                        decision(1, "APPROVE", null)))
                .andExpect(status().isOk());

        awaitRunsOfKind(ticketId, "BUILD", 1L);
        String waitingRunId = jdbcTemplate.queryForObject("SELECT id::text FROM kazan.ticket_agent_runs "
                + "WHERE ticket_id = ?::uuid AND kind = 'BUILD' AND waiting_for_ticket_id = ?::uuid",
                String.class, ticketId, other.ticketId());
        assertEquals(1L, agentCommentsContaining(ticketId, agentId, "shared files backend/src/main/App.java"));

        agentRunSweepService.fireQueuedRuns();
        assertEquals(1L, count("SELECT count(*) FROM kazan.ticket_agent_runs WHERE id = ?::uuid "
                + "AND waiting_for_ticket_id IS NOT NULL", waitingRunId), "the other ticket still builds");

        mockMvc.perform(in(tenant, post(ticketPath(other.ticketId()) + "/agent-runs/" + other.runId() + "/cancel"),
                        ownerJwt(tenant), null))
                .andExpect(status().isOk());
        agentRunSweepService.fireQueuedRuns();

        assertEquals(1L, count("SELECT count(*) FROM kazan.ticket_agent_runs WHERE id = ?::uuid "
                + "AND waiting_for_ticket_id IS NULL", waitingRunId));
    }

    // ---------- start ----------

    @Test
    void startPlanRun_assignedAgentOnTodoTicketWithoutOpenRun_answers201AndQueuesAPlanRun() throws Exception {
        String ticketId = ticketWithEndedPlanRun();

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/agent-runs/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + agentId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("PLAN"))
                .andExpect(jsonPath("$.data.state").value("QUEUED"))
                .andExpect(jsonPath("$.data.agentUserId").value(agentId));

        assertEquals(2L, runsOfKind(ticketId, "PLAN"));
    }

    @Test
    void startPlanRun_ticketHasAnOpenRun_answers409() throws Exception {
        String ticketId = createTicket(agentId);

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/agent-runs/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + agentId + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_021"));

        assertEquals(1L, runsOfKind(ticketId, "PLAN"));
    }

    @Test
    void startPlanRun_userIsNotAnAssignedAgent_answers422() throws Exception {
        String ticketId = ticketWithEndedPlanRun();

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/agent-runs/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + personId() + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_066"));
    }

    @Test
    void startPlanRun_ticketUsedItsPlanRunsOfTheDay_answers429() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        for (int i = 0; i < 2; i++) {
            jdbcTemplate.update("""
                    INSERT INTO kazan.ticket_agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                         kind, state, finished_at)
                    VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, 'PLAN'::kazan_ticket_agent_run_kind_enum,
                            'CANCELLED'::kazan_ticket_agent_run_state_enum, now())
                    """, tenant.id(), ticketId, agentId, ownerUserId(tenant));
        }

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/agent-runs/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + agentId + "\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("GEN_API_004"));
    }

    @Test
    void startPlanRun_agentsOwnToken_answers403AgentActionRefusedAndQueuesNothing() throws Exception {
        String ticketId = ticketWithEndedPlanRun();

        mockMvc.perform(asAgent(token, post(ticketPath(ticketId) + "/agent-runs/start"),
                        "{\"agentUserId\":\"" + agentId + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value(AgentConstant.ACTION_AGENT_RUN_CONTROL));

        assertEquals(1L, runsOfKind(ticketId, "PLAN"));
    }
}
