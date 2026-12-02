package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.agentwork.support.AgentWorkflowFixture;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The agent session's endpoints over HTTP with the machine token an admin registered for the agent. A run
 * is answered only to the agent it belongs to: the agent's own machine starts it and reads it as its next
 * run, another agent's machine of the same organization is refused with 403 KAY_AGW_001, and a person's
 * machine, whose user has no agent organization, finds no run at all (404 KAY_AGW_012), so a leaked or
 * steered credential never acts on a run that is not its own. The routes take no other credential: a
 * person's JWT and the agent token are both refused with 401 KAY_SEC_003. Every refusal leaves the run
 * QUEUED.
 *
 * Each accepted start writes one AGENT_RUN_STARTED entry on the agent's user audit trail, naming the run
 * and the session, so a start made with a leaked token can be traced; a refused start writes none.
 *
 * A start records the organization's active version of the run's workflow and the brief serves that
 * version's text, so the session follows the workflow the server holds and never one from its checkout.
 * With no published version the run fails and the start answers 409.
 *
 * A CI fix run's brief serves the workflow runs that failed when the head of its open pull request turned
 * RED, so the session starts from the checks that failed.
 */
class AgentRunControllerIT extends AbstractAgentRunIT {

    private static final String RUN_NOT_FOUND = "KAY_AGW_012";
    private static final String RUN_OF_ANOTHER_AGENT = "KAY_AGW_001";
    private static final String WORKFLOW_NOT_PUBLISHED = "KAY_AGW_026";

    private String agentId;
    private String machineToken;
    private String ticketId;
    private String runId;

    @BeforeEach
    void setUpFiredRun() throws Exception {
        agentId = fireableAgent();
        machineToken = issueMachineToken(agentId);
        ticketId = createTicket(agentId);
        runId = runIdOf(ticketId, agentId);
        awaitFired(runId);
    }

    private static String startBody(String sessionId) {
        return "{\"sessionId\":\"" + sessionId + "\"}";
    }

    private static String planBody() {
        return "{\"repository\":\"" + APPROVAL_REPOSITORY + "\",\"content\":\"plan\",\"fileScope\":[\"src/\"]}";
    }

    private static String failBody() {
        return "{\"reason\":\"VERIFICATION_FAILED\"}";
    }

    private ResultActions startAsAgent(String sessionId) throws Exception {
        return mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"), startBody(sessionId)));
    }

    /** The values of one detail field of the agent's AGENT_RUN_STARTED audit entries. */
    private List<String> startEntryDetails(String field) {
        return jdbcTemplate.queryForList("SELECT details ->> ? FROM kaya.user_audit_entries WHERE user_id = ?::uuid "
                + "AND action::text = 'AGENT_RUN_STARTED'", String.class, field, agentId);
    }

    private void assertStillQueued() {
        Map<String, Object> stored = run(runId);
        assertEquals("QUEUED", stored.get("state"));
        assertNull(stored.get("session_id"));
        assertNull(stored.get("started_at"));
    }

    @Test
    void startRun_agentsOwnMachine_startsTheRunAndServesItsBrief() throws Exception {
        startAsAgent("session-own")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runId").value(runId))
                .andExpect(jsonPath("$.data.kind").value("PLAN"))
                .andExpect(jsonPath("$.data.agentUserId").value(agentId))
                .andExpect(jsonPath("$.data.ticket.id").value(ticketId));

        Map<String, Object> stored = run(runId);
        assertEquals("RUNNING", stored.get("state"));
        assertEquals("session-own", stored.get("session_id"));
    }

    @Test
    void getNextRun_agentsOwnMachine_answersItsQueuedRun() throws Exception {
        mockMvc.perform(asAgent(machineToken, get(AGENT_RUNS + "next"), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(runId))
                .andExpect(jsonPath("$.data.state").value("QUEUED"));
    }

    @Test
    void agentEndpoints_anotherAgentsMachine_answer403RunOfAnotherAgentAndLeaveTheRunQueued() throws Exception {
        String otherAgentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC,
                "KAZAN", "KAYA");
        String otherToken = issueMachineToken(otherAgentId);

        for (MockHttpServletRequestBuilder call : agentCalls(otherToken)) {
            mockMvc.perform(call)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value(RUN_OF_ANOTHER_AGENT));
        }
        mockMvc.perform(asAgent(otherToken, get(AGENT_RUNS + "next"), null))
                .andExpect(status().isNoContent());

        assertStillQueued();
    }

    @Test
    void agentEndpoints_personsMachine_answer404RunNotFoundAndLeaveTheRunQueued() throws Exception {
        String personToken = issueMachineToken(ownerUserId(tenant));

        for (MockHttpServletRequestBuilder call : agentCalls(personToken)) {
            mockMvc.perform(call)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value(RUN_NOT_FOUND));
        }
        mockMvc.perform(asAgent(personToken, get(AGENT_RUNS + "next"), null))
                .andExpect(status().isNoContent());

        assertStillQueued();
    }

    @Test
    void agentEndpoints_personsJwt_answer401MachineTokenRefusedAndLeaveTheRunQueued() throws Exception {
        for (MockHttpServletRequestBuilder call : personCalls()) {
            mockMvc.perform(call)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));
        }
        mockMvc.perform(in(tenant, get(AGENT_RUNS + "next"), ownerJwt(tenant), null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));

        assertStillQueued();
    }

    // The agent token opens Kazan for the session's ticket work; only the machine token acts on a run.
    @Test
    void agentEndpoints_agentsOwnAgentToken_answer401MachineTokenRefusedAndLeaveTheRunQueued() throws Exception {
        String agentToken = issueToken(tenant, agentId);

        for (MockHttpServletRequestBuilder call : agentCalls(agentToken)) {
            mockMvc.perform(call)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));
        }
        mockMvc.perform(asAgent(agentToken, get(AGENT_RUNS + "next"), null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));

        assertStillQueued();
    }

    @Test
    void startRun_acceptedThenRepeated_writesOneAgentRunStartedEntryForTheAcceptedStart() throws Exception {
        startAsAgent("session-audited").andExpect(status().isOk());

        startAsAgent("session-repeated")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAY_AGW_017"));

        assertEquals(1L, auditCount(agentId, "AGENT_RUN_STARTED"));
        assertEquals(List.of(runId), startEntryDetails(AgentRunConstant.FIELD_RUN_ID));
        assertEquals(List.of("session-audited"), startEntryDetails(AgentRunConstant.FIELD_SESSION_ID));
        assertEquals(List.of("PLAN"), startEntryDetails(AgentRunConstant.FIELD_KIND));
    }

    @Test
    void startRun_refusedAsBusy_writesNoAgentRunStartedEntryForIt() throws Exception {
        startAsAgent("session-first").andExpect(status().isOk());
        String secondRunId = queuedBuildRun(agentId).runId();
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + secondRunId + "/start"),
                        startBody("session-second")))
                .andExpect(status().isOk());
        String busyRunId = queuedBuildRun(agentId).runId();

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + busyRunId + "/start"),
                        startBody("session-busy")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAY_AGW_020"));

        assertEquals(2L, auditCount(agentId, "AGENT_RUN_STARTED"));
        assertEquals(List.of("session-first", "session-second"),
                startEntryDetails(AgentRunConstant.FIELD_SESSION_ID).stream().sorted().toList());
        assertEquals("QUEUED", run(busyRunId).get("state"));
    }

    @Test
    void startRun_workflowNotPublished_answers409AndKeepsTheRunFailed() throws Exception {
        unpublishAgentWorkflows();

        startAsAgent("session-unpublished")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(WORKFLOW_NOT_PUBLISHED))
                .andExpect(jsonPath("$.error.errorValues.runId").value(runId))
                .andExpect(jsonPath("$.error.errorValues.workflow").value(AgentWorkflowConstant.WORKFLOW_PLAN));

        Map<String, Object> stored = run(runId);
        assertEquals("FAILED", stored.get("state"));
        assertEquals(AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, stored.get("failure_reason"));
        assertNull(stored.get("session_id"));
        assertNull(stored.get("started_at"));
        assertEquals(0L, auditCount(agentId, "AGENT_RUN_STARTED"));
    }

    @Test
    void startRun_releasedWorkflow_namesItsPathInTheBriefAndServesNoText() throws Exception {
        startAsAgent("session-workflow")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.workflowPath").value(".agents/workflows/agent-run-plan.md"))
                .andExpect(jsonPath("$.data.workflow").doesNotExist());
    }

    // A build works in the repository its plan names, so the newest release of that repository decides.
    @Test
    void startRun_buildRunWhosePlanRepositoryReleaseLacksTheBuildWorkflow_answers409AndFailsTheRun()
            throws Exception {
        String buildRunId = queuedBuildRun(agentId).runId();
        AgentWorkflowFixture.publish(jdbcTemplate, UUID.fromString(tenant.id()), UUID.fromString(ownerUserId(tenant)),
                List.of(AgentWorkflowConstant.WORKFLOW_PLAN, AgentWorkflowConstant.WORKFLOW_FIX));

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + buildRunId + "/start"), startBody("session-build")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(WORKFLOW_NOT_PUBLISHED))
                .andExpect(jsonPath("$.error.errorValues.workflow").value(AgentWorkflowConstant.WORKFLOW_BUILD));

        assertEquals("FAILED", run(buildRunId).get("state"));
        assertEquals(AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, run(buildRunId).get("failure_reason"));
    }

    @Test
    void startRun_ciFixRunOnARedPullRequest_servesTheFailedWorkflowRunsInTheBrief() throws Exception {
        BuildRun build = queuedBuildRun(agentId);
        jdbcTemplate.update("UPDATE kaya.agent_runs SET state = 'SUCCEEDED'::kaya_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
        // A fire round still running would check the CI_FIX run's head on GitHub, which this test does not stub.
        awaitFireRoundsDone();
        String runUrl = "https://github.com/" + APPROVAL_REPOSITORY + "/actions/runs/11";
        // A pull request number is unique per repository across every test class, so each test draws its own.
        int number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        jdbcTemplate.update("""
                INSERT INTO kaya.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                              repository_full_name, number, url, head_branch,
                                                              ci_state, ci_failures)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/red',
                        'RED'::kaya_agent_pull_request_ci_state_enum, ?::jsonb)
                """, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY, number,
                "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number,
                "[{\"workflowName\":\"backend-ci\",\"url\":\"" + runUrl + "\"}]");
        String ciFixRunId = jdbcTemplate.queryForObject("""
                INSERT INTO kaya.agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     plan_id, kind)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?::uuid, 'CI_FIX'::kaya_agent_run_kind_enum)
                RETURNING id::text
                """, String.class, tenant.id(), build.ticketId(), agentId, ownerUserId(tenant), build.planId());

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + ciFixRunId + "/start"),
                        startBody("session-ci-fix")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("CI_FIX"))
                .andExpect(jsonPath("$.data.pullRequest.number").value(number))
                .andExpect(jsonPath("$.data.ciFailures.length()").value(1))
                .andExpect(jsonPath("$.data.ciFailures[0].workflowName").value("backend-ci"))
                .andExpect(jsonPath("$.data.ciFailures[0].url").value(runUrl));
    }

    /** The start, plan, finish and fail of the run, each called with the given bearer token. */
    private List<MockHttpServletRequestBuilder> agentCalls(String token) {
        return List.of(
                asAgent(token, post(AGENT_RUNS + runId + "/start"), startBody("session-other")),
                asAgent(token, post(AGENT_RUNS + runId + "/plan"), planBody()),
                asAgent(token, post(AGENT_RUNS + runId + "/finish"), null),
                asAgent(token, post(AGENT_RUNS + runId + "/fail"), failBody()));
    }

    /** The start, plan, finish and fail of the run, each called by the tenant's OWNER, the agent's owner. */
    private List<MockHttpServletRequestBuilder> personCalls() {
        return List.of(
                in(tenant, post(AGENT_RUNS + runId + "/start"), ownerJwt(tenant), startBody("session-person")),
                in(tenant, post(AGENT_RUNS + runId + "/plan"), ownerJwt(tenant), planBody()),
                in(tenant, post(AGENT_RUNS + runId + "/finish"), ownerJwt(tenant), null),
                in(tenant, post(AGENT_RUNS + runId + "/fail"), ownerJwt(tenant), failBody()));
    }
}
