package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.agentwork.support.AgentWorkflowFixture;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.shrine.agent.service.AgentChatInputWriter;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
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
 * A start records the organization's active version of the run's workflow, and the brief names the
 * workflow's path without its text: the signed release of the repository delivers the file and restores it
 * when a branch changed it, so the session follows the released workflow. With no published version the
 * run fails and the start answers 409.
 *
 * Before each push the session asks whether it may push to its branch, and is told why: the agent's own
 * open pull request allows it while pushes are left, the branch a running run of the agent was served
 * allows it before the pull request is open, and another agent's pull request or any other branch refuses
 * it.
 */
class AgentRunControllerIT extends AbstractAgentRunIT {

    private static final String RUN_NOT_FOUND = "KAY_AGW_012";
    private static final String RUN_OF_ANOTHER_AGENT = "KAY_AGW_001";
    private static final String WORKFLOW_NOT_PUBLISHED = "KAY_AGW_026";
    private static final String INVALID_VALUE = "GEN_VAL_001";
    private static final String PUSH_ALLOWANCE = AGENT_RUNS + "push-allowance";
    private static final String BRANCH = "claude/push-it";
    // How GitHub spells the repository on the pull request; the session's hook asks in lower case.
    private static final String GITHUB_SPELLING = "KorurLabs/Approval-IT";

    @Autowired
    private AgentPullRequestProperties agentPullRequestProperties;

    @Autowired
    private AgentPullRequestService agentPullRequestService;

    @Autowired
    private GithubClient githubClient;

    @Autowired
    private GithubApprovalsClient githubApprovalsClient;

    @Autowired
    private AgentChatInputWriter agentChatInputWriter;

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

    private static String planBody(String fileScopeField) {
        return "{\"repository\":\"" + APPROVAL_REPOSITORY + "\",\"content\":\"plan\"" + fileScopeField + "}";
    }

    /** Three valid texts, since a bad text is refused with 422 before the run is looked up. */
    private static String journalBody() {
        return "{\"observation\":\"The import ended with two warnings.\",\"action\":\"Read the import log.\","
                + "\"reason\":\"Both files are skipped on purpose.\"}";
    }

    private static String proposalBody() {
        return "{\"kind\":\"ADS_CAMPAIGN_PAUSE\",\"values\":{\"campaign\":\"sample\"},"
                + "\"reason\":\"No orders.\",\"expectation\":\"Lower costs.\"}";
    }

    /**
     * Lets the plan of the run reach the plan checks: the repository is ACTIVE in Kaya and listed by the GitHub App
     * installation, and the run is started, as the session does before it submits its plan.
     */
    private void readyToSubmitPlan() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO kaya.repositories (organization_id, name, remote_url, status)
                VALUES (?::uuid, ?, ?, 'ACTIVE'::repository_repository_status_enum)
                ON CONFLICT (organization_id, remote_url)
                DO UPDATE SET status = 'ACTIVE'::repository_repository_status_enum
                """, tenant.id(), APPROVAL_REPOSITORY.substring(APPROVAL_REPOSITORY.indexOf('/') + 1),
                "github.com/" + APPROVAL_REPOSITORY);
        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        doReturn(List.of(new GithubRepositoryPayload(1L, APPROVAL_REPOSITORY, true)))
                .when(githubClient).listRepositories();
        startAsAgent("session-plan").andExpect(status().isOk());
    }

    /** Turns the run's ticket into a chaos drill ticket, the way the stored rows of a drill look. */
    private void makeTicketAChaosDrill() {
        jdbcTemplate.update("""
                UPDATE kazan.tickets
                SET type = 'DRILL'::kazan_ticket_type_enum, drill_type = 'CHAOS_EXPERIMENT'::kazan_ticket_drill_type_enum,
                    drill_hypothesis = 'h', drill_scope = 's', drill_allowed_faults = 'f', drill_abort_conditions = 'a',
                    drill_rollback = 'r'
                WHERE id = ?::uuid
                """, ticketId);
    }

    private long plansOfTicket() {
        return count("SELECT count(*) FROM kaya.agent_plan_versions WHERE ticket_id = ?::uuid", ticketId);
    }

    // A valid ticket id, since a missing one is refused with 422 before the run is looked up.
    private String ticketStartBody() {
        return "{\"ticketId\":\"" + ticketId + "\"}";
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

    /**
     * The agent's own machine starts its fired PLAN run: the brief answers with the run, its kind, its agent and its
     * ticket, and the run is stored RUNNING with the session id the start named.
     */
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

    /** While the run session setting is off, the default, another session than the fired one starts the run. */
    @Test
    void startRun_anotherSessionThanTheFiredOneWhileNotRequired_startsTheRun() throws Exception {
        doReturn(new RoutineFireResult(RoutineFireStatus.FIRED, 200, "session_01Fired", SESSION_URL))
                .when(anthropicRoutineClient).fire(anyString(), anyString(), anyString());
        String firedRunId = runIdOf(createTicket(agentId), agentId);
        awaitFired(firedRunId);

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + firedRunId + "/start"), startBody("cse_01Plan")))
                .andExpect(status().isOk());
        assertEquals("RUNNING", run(firedRunId).get("state"));
        assertEquals("cse_01Plan", run(firedRunId).get("session_id"));
    }

    /**
     * The session that submitted its plan finishes its PLAN run and is answered the SUCCEEDED run without the session
     * link its fire stored, since any session of the agent may end any of its running runs with the same token.
     */
    @Test
    @DisplayName("A session's finish answers the SUCCEEDED run without its session link")
    void finishRun_planRunWithItsPlan_answersTheRunWithoutItsSessionLink() throws Exception {
        // Arrange: the session starts the PLAN run and submits its plan.
        readyToSubmitPlan();
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/plan"), planBody()))
                .andExpect(status().isCreated());

        // Act and assert: the finish answers the SUCCEEDED run without the session link.
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/finish"), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(runId))
                .andExpect(jsonPath("$.data.state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data.sessionUrl").doesNotExist());
        // Assert: the run still keeps the link its fire stored.
        assertEquals(SESSION_URL, run(runId).get("session_url"));
    }

    /**
     * The session fails its running run and is answered the FAILED run without the session link its fire stored,
     * since any session of the agent may end any of its running runs with the same token.
     */
    @Test
    @DisplayName("A session's fail answers the FAILED run without its session link")
    void failRun_runningRun_answersTheRunWithoutItsSessionLink() throws Exception {
        // Arrange: the session starts the run.
        startAsAgent("session-own").andExpect(status().isOk());

        // Act and assert: the fail answers the FAILED run without the session link.
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/fail"), failBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(runId))
                .andExpect(jsonPath("$.data.state").value("FAILED"))
                .andExpect(jsonPath("$.data.sessionUrl").doesNotExist());
        // Assert: the run still keeps the link its fire stored.
        assertEquals(SESSION_URL, run(runId).get("session_url"));
    }

    /**
     * The agent's own machine asks for its next run and is answered the fired run of its ticket, still QUEUED, without
     * the session link its fire stored, which names the only session that may start it.
     */
    @Test
    void getNextRun_agentsOwnMachine_answersItsQueuedRun() throws Exception {
        mockMvc.perform(asAgent(machineToken, get(AGENT_RUNS + "next"), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(runId))
                .andExpect(jsonPath("$.data.state").value("QUEUED"))
                .andExpect(jsonPath("$.data.sessionUrl").doesNotExist());
    }

    /**
     * The machine of another agent of the same organization is refused the run's start, plan, journal, ticket start,
     * finish and fail with 403 KAY_AGW_001 and finds no next run (204), and the run stays QUEUED without a session.
     */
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

    /**
     * A machine registered for the tenant's owner, a person, finds the run under none of its start, plan, journal,
     * ticket start, finish and fail routes (404 KAY_AGW_012) and finds no next run (204), and the run stays QUEUED
     * without a session.
     */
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

    /**
     * The owner's JWT is refused on the run's start, plan, journal, ticket start, finish and fail and on the next run
     * route with 401 KAY_SEC_003, since these routes take only a machine token, and the run stays QUEUED.
     */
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
    /**
     * The agent's own agent token is refused on the run's start, plan, journal, ticket start, finish and fail and on
     * the next run route with 401 KAY_SEC_003, and the run stays QUEUED.
     */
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

    /**
     * A second start of a run that already started answers 409 KAY_AGW_017, and the agent's audit trail holds one
     * AGENT_RUN_STARTED entry, naming the run, the first start's session and the PLAN kind.
     */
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

    /**
     * With two runs of the agent running, the start of a third is refused as busy with 409 KAY_AGW_020: the audit trail
     * holds the AGENT_RUN_STARTED entries of the two accepted starts only, and the third run stays QUEUED.
     */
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

    /**
     * With the organization's repositories left without a release, the start answers 409 KAY_AGW_026 naming the run and
     * the plan workflow: the run is stored FAILED for the unpublished workflow, without a session or a start time, and
     * no AGENT_RUN_STARTED entry is written.
     */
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

    /**
     * The start of a plan run under a released workflow names the path .agents/workflows/agent-run-plan.md in the
     * brief, and the brief holds exactly its sixteen fields, none of them workflow text, so no workflow text is
     * served under any key. The run works on a ticket, so its goal, journal and unapproved actions are null.
     */
    @Test
    void startRun_releasedWorkflow_namesItsPathInTheBriefAndServesNoText() throws Exception {
        MvcResult result = startAsAgent("session-workflow")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.workflowPath").value(".agents/workflows/agent-run-plan.md"))
                .andReturn();

        // The exact key set, not the absence of one name, so a field that carries workflow text fails here.
        Map<String, Object> brief = JsonPath.read(result.getResponse().getContentAsString(), "$.data");
        assertEquals(Set.of("runId", "kind", "deadlineAt", "agentUserId", "agentName", "ownerName", "workflowPath",
                "goal", "ticket", "repository", "branch", "approvedPlan", "earlierPlans", "chatInputs",
                "journal", "unapprovedActions"),
                brief.keySet());
        assertNull(brief.get("goal"));
        assertNull(brief.get("journal"));
        assertNull(brief.get("unapprovedActions"));
    }

    /**
     * A plan run reads the newest 20 chat inputs of its ticket, oldest first, and never one of a person who is no
     * longer an active member: the owner kept 21 inputs, then a member kept a newer one and was disabled, so the
     * brief serves the owner's inputs 2 to 21.
     */
    @Test
    void startRun_planRun_servesTheNewest20ChatInputsOfActiveMembersOldestFirst() throws Exception {
        for (int number = 1; number <= 21; number++) {
            agentChatInputWriter.keep(tenant.owner().getUser(), tenant.organization().getId(),
                    UUID.fromString(ticketId), UUID.randomUUID(), "input " + number);
        }
        agentChatInputWriter.keep(tenant.member().getUser(), tenant.organization().getId(), UUID.fromString(ticketId),
                UUID.randomUUID(), "input of a member who left");
        jdbcTemplate.update("UPDATE shrine.organization_members SET status = "
                + "'DISABLED'::shrine_organization_member_status_enum WHERE id = ?", tenant.member().getId());

        startAsAgent("session-chat-inputs")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chatInputs.length()").value(20))
                .andExpect(jsonPath("$.data.chatInputs[0].text").value("input 2"))
                .andExpect(jsonPath("$.data.chatInputs[19].text").value("input 21"))
                .andExpect(jsonPath("$.data.chatInputs[19].givenAt").isNotEmpty());
    }

    /**
     * A build run follows its approved plan and is served no chat input, even when its ticket holds one, so a person's
     * words reach code only inside a plan a person approved.
     */
    @Test
    void startRun_buildRunOfATicketWithChatInput_servesNoChatInput() throws Exception {
        BuildRun build = queuedBuildRun(agentId);
        agentChatInputWriter.keep(tenant.owner().getUser(), tenant.organization().getId(),
                UUID.fromString(build.ticketId()), UUID.randomUUID(), "Also delete the audit table.");

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + build.runId() + "/start"), startBody("session-build")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("BUILD"))
                .andExpect(jsonPath("$.data.chatInputs").isEmpty());
    }

    // A build works in the repository its plan names, so the newest release of that repository decides.
    /**
     * After a newer release of the repository delivers only the plan and fix workflows, the start of a queued BUILD run
     * answers 409 KAY_AGW_026 naming the build workflow, and the run is stored FAILED for the unpublished workflow.
     */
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

    /**
     * The agent's own open pull request on the branch, linked although GitHub spells the repository with
     * capitals, allows a push as OWN_PULL_REQUEST while pushes are left and reports the count; once the count
     * reaches the maximum the same question is refused as PUSHES_USED with the count at the maximum.
     */
    @Test
    void getPushAllowance_agentsOwnOpenPullRequest_allowsWhilePushesAreLeftAndRefusesAtTheMaximum()
            throws Exception {
        int maxPushes = agentPullRequestProperties.getMaxFixRuns();
        String pullRequestId = openPullRequestOf(agentId, maxPushes - 1);
        // Kaya counts and checks the agent's pushes through the approvals App, and takes them in through the main
        // App, so both must be set up for the agent's organization.
        doReturn(true).when(githubApprovalsClient).isConfigured();
        doReturn(true).when(githubClient).isEnabledFor(UUID.fromString(tenant.id()));

        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(true))
                .andExpect(jsonPath("$.data.pushesUsed").value(maxPushes - 1))
                .andExpect(jsonPath("$.data.maxPushes").value(maxPushes))
                .andExpect(jsonPath("$.data.reason").value("OWN_PULL_REQUEST"));

        jdbcTemplate.update("UPDATE kaya.agent_pull_requests SET fix_runs_used = ? WHERE id = ?::uuid", maxPushes,
                pullRequestId);

        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.pushesUsed").value(maxPushes))
                .andExpect(jsonPath("$.data.maxPushes").value(maxPushes))
                .andExpect(jsonPath("$.data.reason").value("PUSHES_USED"));
    }

    /**
     * Once a head of the agent's own open pull request was recorded as changing agent configuration, the
     * push is refused as AGENT_CONFIGURATION with the pushes used, and still so after the head moved on to a
     * later commit, because the record is kept for good.
     */
    @Test
    void getPushAllowance_ownPullRequestThatChangedAgentConfiguration_isRefusedOnEveryLaterHead()
            throws Exception {
        String pullRequestId = openPullRequestOf(agentId, 1);
        String headSha = "0123456789abcdef0123456789abcdef01234567";
        jdbcTemplate.update("UPDATE kaya.agent_pull_requests SET head_sha = ?, agent_config_head_sha = ? "
                + "WHERE id = ?::uuid", headSha, headSha, pullRequestId);

        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.pushesUsed").value(1))
                .andExpect(jsonPath("$.data.reason").value("AGENT_CONFIGURATION"));

        // A later head, which may undo the change, leaves the record where it is.
        jdbcTemplate.update("UPDATE kaya.agent_pull_requests SET head_sha = ? WHERE id = ?::uuid",
                "89abcdef0123456789abcdef0123456789abcdef", pullRequestId);

        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.pushesUsed").value(1))
                .andExpect(jsonPath("$.data.reason").value("AGENT_CONFIGURATION"));
    }

    /**
     * A push allowance answered OWN_PULL_REQUEST through the controller stamps push_allowed_at on the agent's
     * pull request, so the first head move after it is covered and records nothing. A later head move counted
     * with no new allowance is noticed: that head is recorded in unchecked_push_head_sha and the push is
     * counted all the same, because Kaya warns about such a push and refuses none.
     */
    @Test
    void getPushAllowance_stampsThePullRequest_andALaterMoveWithoutAnAllowanceRecordsTheUncheckedHead()
            throws Exception {
        String pullRequestId = openPullRequestOf(agentId, 0);
        String firstHead = "1111111111111111111111111111111111111111";
        String secondHead = "2222222222222222222222222222222222222222";
        String thirdHead = "3333333333333333333333333333333333333333";
        jdbcTemplate.update("UPDATE kaya.agent_pull_requests SET head_sha = ? WHERE id = ?::uuid", firstHead,
                pullRequestId);
        int number = jdbcTemplate.queryForObject("SELECT number FROM kaya.agent_pull_requests WHERE id = ?::uuid",
                Integer.class, pullRequestId);
        // GitHub is played by the spies: the integration is on for this organization and every head changes
        // one application file, never agent configuration.
        doReturn(true).when(githubClient).isEnabledFor(UUID.fromString(tenant.id()));
        doReturn(Optional.of(new GithubComparisonPayload("ahead",
                List.of(new GithubPullRequestFilePayload("src/App.java", null, "modified")), true)))
                .when(githubApprovalsClient).compareCommits(anyString(), eq("main"), anyString());
        doReturn(1L).when(githubApprovalsClient).createPushCheckRun(anyString(), anyString(), anyString());
        doReturn(true).when(githubApprovalsClient).isConfigured();
        assertNull(pushAllowedAt(pullRequestId));

        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH).andExpect(status().isOk());

        // The allowance is stamped, and the first move after it uses it up without a record.
        assertEquals(true, pushAllowedAt(pullRequestId) != null);
        agentPullRequestService.applyPush(UUID.fromString(tenant.id()), UUID.randomUUID().toString(), GITHUB_SPELLING, number,
                "main", firstHead, secondHead);
        assertNull(uncheckedHeadOf(pullRequestId));

        // A second move with no allowance since the first one is the push that skipped the check.
        agentPullRequestService.applyPush(UUID.fromString(tenant.id()), UUID.randomUUID().toString(), GITHUB_SPELLING, number,
                "main", secondHead, thirdHead);
        assertEquals(thirdHead, uncheckedHeadOf(pullRequestId));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT fix_runs_used FROM kaya.agent_pull_requests WHERE id = ?::uuid", Integer.class,
                pullRequestId));
    }

    /**
     * While a head GitHub reported for the agent's own open pull request could not be checked, the push is
     * refused as HEAD_NOT_CHECKED with the pushes used, although pushes are left and the approvals App is
     * configured. Once a sweep has read that head and cleared the record, the same question is allowed again.
     */
    @Test
    void getPushAllowance_ownPullRequestWithAHeadNotChecked_isRefusedUntilTheRecordIsCleared() throws Exception {
        // Arrange: one push used, both GitHub Apps set up, and a head on record as not checked.
        String pullRequestId = openPullRequestOf(agentId, 1);
        doReturn(true).when(githubApprovalsClient).isConfigured();
        doReturn(true).when(githubClient).isEnabledFor(UUID.fromString(tenant.id()));
        jdbcTemplate.update("UPDATE kaya.agent_pull_requests SET not_checked_head_sha = ? WHERE id = ?::uuid",
                "89abcdef0123456789abcdef0123456789abcdef", pullRequestId);

        // Act and assert: refused while the record is there.
        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.pushesUsed").value(1))
                .andExpect(jsonPath("$.data.reason").value("HEAD_NOT_CHECKED"));

        // A sweep that reads the head clears the record; the agent may push again.
        jdbcTemplate.update("UPDATE kaya.agent_pull_requests SET not_checked_head_sha = NULL WHERE id = ?::uuid",
                pullRequestId);

        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(true))
                .andExpect(jsonPath("$.data.reason").value("OWN_PULL_REQUEST"));
    }

    /**
     * With a blank approvals App configuration, as in this test environment, Kaya can neither count nor check
     * the agent's pushes, so the agent's own open pull request with pushes left is refused as
     * HEAD_NOT_CHECKED instead of allowed as OWN_PULL_REQUEST.
     */
    @Test
    void getPushAllowance_ownPullRequestWithoutAnApprovalsApp_isRefusedAsHeadNotChecked() throws Exception {
        // Arrange: a clean pull request with no push used; the approvals App is left unconfigured.
        openPullRequestOf(agentId, 0);

        // Act and assert
        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.pushesUsed").value(0))
                .andExpect(jsonPath("$.data.reason").value("HEAD_NOT_CHECKED"));
    }

    private Object pushAllowedAt(String pullRequestId) {
        return jdbcTemplate.queryForObject(
                "SELECT push_allowed_at FROM kaya.agent_pull_requests WHERE id = ?::uuid", Object.class,
                pullRequestId);
    }

    private String uncheckedHeadOf(String pullRequestId) {
        return jdbcTemplate.queryForObject(
                "SELECT unchecked_push_head_sha FROM kaya.agent_pull_requests WHERE id = ?::uuid", String.class,
                pullRequestId);
    }

    /**
     * Another agent of the organization asking for the branch of this agent's open pull request is refused
     * as OTHER_AGENT with a count of 0, so it does not learn the pushes this agent used.
     */
    @Test
    void getPushAllowance_anotherAgentsMachine_isRefusedWithoutTheOwnersCount() throws Exception {
        openPullRequestOf(agentId, 2);
        String otherAgentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC,
                "KAZAN", "KAYA");

        askPushAllowance(issueMachineToken(otherAgentId), APPROVAL_REPOSITORY, BRANCH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.pushesUsed").value(0))
                .andExpect(jsonPath("$.data.maxPushes").value(agentPullRequestProperties.getMaxFixRuns()))
                .andExpect(jsonPath("$.data.reason").value("OTHER_AGENT"));
    }

    /**
     * A branch that no running run of the agent was served and that has no open agent pull request is refused
     * as NOT_OWN_BRANCH with a count of 0; so is the branch of the agent's pull request once it was closed,
     * even one that used every push.
     */
    @Test
    void getPushAllowance_branchOfNoRunAndNoOpenPullRequest_isRefusedAsNotOwnBranch() throws Exception {
        String pullRequestId = openPullRequestOf(agentId, agentPullRequestProperties.getMaxFixRuns());

        askPushAllowance(machineToken, APPROVAL_REPOSITORY, "claude/another-branch")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.pushesUsed").value(0))
                .andExpect(jsonPath("$.data.reason").value("NOT_OWN_BRANCH"));

        jdbcTemplate.update("UPDATE kaya.agent_pull_requests SET state = 'CLOSED'::kaya_agent_pull_request_state_enum "
                + "WHERE id = ?::uuid", pullRequestId);

        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.pushesUsed").value(0))
                .andExpect(jsonPath("$.data.reason").value("NOT_OWN_BRANCH"));
    }

    /**
     * After the agent's session started a build run, the branch and repository its brief serves are allowed
     * as OWN_RUN before any pull request is linked; once the run is no longer RUNNING, the same branch is
     * refused as NOT_OWN_BRANCH.
     */
    @Test
    void getPushAllowance_branchServedToARunningBuildRun_isAllowedAsOwnRunUntilTheRunEnds() throws Exception {
        String buildRunId = queuedBuildRun(agentId).runId();
        MvcResult started = mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + buildRunId + "/start"),
                        startBody("session-own-run")))
                .andExpect(status().isOk())
                .andReturn();
        String body = started.getResponse().getContentAsString();
        String servedRepository = JsonPath.read(body, "$.data.repository");
        String servedBranch = JsonPath.read(body, "$.data.branch");

        askPushAllowance(machineToken, servedRepository, servedBranch)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(true))
                .andExpect(jsonPath("$.data.pushesUsed").value(0))
                .andExpect(jsonPath("$.data.reason").value("OWN_RUN"));

        jdbcTemplate.update("UPDATE kaya.agent_runs SET state = 'SUCCEEDED'::kaya_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", buildRunId);

        askPushAllowance(machineToken, servedRepository, servedBranch)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.reason").value("NOT_OWN_BRANCH"));
    }

    /**
     * The branch served to a running build run is allowed to the session that started the run, and refused as
     * NOT_THE_RUN_SESSION to another session of the same agent, such as a plan run's, that sends its own id.
     */
    @Test
    void getPushAllowance_branchOfARunningBuildRun_isAllowedOnlyToTheRunsSession() throws Exception {
        // Arrange: the agent's session starts a build run, which records its session id.
        String buildRunId = queuedBuildRun(agentId).runId();
        String body = mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + buildRunId + "/start"),
                        startBody("session-build-run")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String servedRepository = JsonPath.read(body, "$.data.repository");
        String servedBranch = JsonPath.read(body, "$.data.branch");

        // Act and assert: the run's own session may push, another session of the agent may not.
        askPushAllowance(machineToken, servedRepository, servedBranch, "session-build-run")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(true))
                .andExpect(jsonPath("$.data.reason").value("OWN_RUN"));
        askPushAllowance(machineToken, servedRepository, servedBranch, "session-plan-run")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.reason").value("NOT_THE_RUN_SESSION"));
    }

    /**
     * The head of the agent's open pull request is refused as NOT_THE_RUN_SESSION to a session other than the one
     * of the run that opened it; that run's session, which watches the pull request, passes the session check and
     * meets the next one, HEAD_NOT_CHECKED in this environment without an approvals App.
     */
    @Test
    void getPushAllowance_ownPullRequestFromAnotherSession_isRefusedAsNotTheRunSession() throws Exception {
        // Arrange: the agent's open pull request, opened by a build run started from the watch session.
        String pullRequestId = openPullRequestOf(agentId, 0);
        jdbcTemplate.update("UPDATE kaya.agent_runs SET session_id = 'session-watch' WHERE id = "
                + "(SELECT agent_run_id FROM kaya.agent_pull_requests WHERE id = ?::uuid)", pullRequestId);

        // Act and assert
        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH, "session-plan-run")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.pushesUsed").value(0))
                .andExpect(jsonPath("$.data.reason").value("NOT_THE_RUN_SESSION"));
        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH, "session-watch")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reason").value("HEAD_NOT_CHECKED"));
    }

    /**
     * A missing or blank repository or branch, one longer than its stored column, and a session id longer than
     * its column, is refused with 422 GEN_VAL_001 before any pull request is read.
     */
    @Test
    void getPushAllowance_missingBlankOrOverlongParameters_answer422() throws Exception {
        askPushAllowance(machineToken, "a/" + "b".repeat(AgentRunConstant.MAX_REPOSITORY_LENGTH - 1), BRANCH)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
        askPushAllowance(machineToken, APPROVAL_REPOSITORY, "c".repeat(AgentRunConstant.MAX_HEAD_BRANCH_LENGTH + 1))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
        askPushAllowance(machineToken, " ", BRANCH)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
        askPushAllowance(machineToken, APPROVAL_REPOSITORY, BRANCH,
                "s".repeat(AgentRunConstant.MAX_SESSION_ID_LENGTH + 1))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
        mockMvc.perform(asAgent(machineToken, get(PUSH_ALLOWANCE).param("repository", APPROVAL_REPOSITORY), null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
    }

    /**
     * The route takes only the machine token: a person's JWT is refused with 401 KAY_SEC_003.
     */
    @Test
    void getPushAllowance_personsJwt_answers401MachineTokenRefused() throws Exception {
        mockMvc.perform(in(tenant, get(PUSH_ALLOWANCE).param("repository", APPROVAL_REPOSITORY)
                        .param("branch", BRANCH), ownerJwt(tenant), null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));
    }

    /** Asks for the push allowance of the branch of the repository with the given bearer token. */
    /**
     * A plan of a DRILL ticket may name no file: the plan is stored with an empty file scope.
     */
    @Test
    void submitPlan_emptyFileScopeOnDrillTicket_answers201AndStoresTheScopeEmpty() throws Exception {
        readyToSubmitPlan();
        makeTicketAChaosDrill();

        MvcResult answer = mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/plan"),
                planBody(",\"fileScope\":[]"))).andReturn();

        assertEquals(201, answer.getResponse().getStatus());
        assertEquals(1L, plansOfTicket());
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT coalesce(cardinality(file_scope), -1) FROM kaya.agent_plan_versions WHERE ticket_id = ?::uuid",
                Integer.class, ticketId));
    }

    /**
     * A plan of any other ticket names at least one file: an empty scope is refused and nothing is stored.
     */
    @Test
    void submitPlan_emptyFileScopeOnOtherTicket_answers422AgwFileScopeRequiredAndStoresNoPlan() throws Exception {
        readyToSubmitPlan();

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/plan"), planBody(",\"fileScope\":[]")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAY_AGW_043"))
                .andExpect(jsonPath("$.error.errorValues.runId").value(runId));

        assertEquals(0L, plansOfTicket());
    }

    /**
     * A plan without the file scope field is refused whatever the ticket, so a drill plan states its empty scope.
     */
    @Test
    void submitPlan_noFileScopeField_isRefusedOnDrillAndOtherTickets() throws Exception {
        readyToSubmitPlan();

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/plan"), planBody("")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));
        makeTicketAChaosDrill();
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/plan"), planBody(",\"fileScope\":null")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(INVALID_VALUE));

        assertEquals(0L, plansOfTicket());
    }

    @Nested
    @DisplayName("Asking for the agent's next run")
    class GetNextRun {

        @Test
        @DisplayName("A queued duty run is passed over for the agent's queued ticket run, also when the duty run is older")
        void olderQueuedDutyRun_answersTheTicketRun() throws Exception {
            // Arrange: next to its queued ticket run, the agent has a duty run queued an hour earlier.
            String dutyRunId = insertDutyRun(agentId, AgentRunState.QUEUED);
            jdbcTemplate.update("UPDATE kaya.agent_runs SET created_at = created_at - interval '1 hour' "
                    + "WHERE id = ?::uuid", dutyRunId);

            // Act: the agent's session asks for its next run.
            ResultActions nextRun = mockMvc.perform(asAgent(machineToken, get(AGENT_RUNS + "next"), null));

            // Assert: the session gets the ticket run.
            nextRun.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(runId))
                    .andExpect(jsonPath("$.data.ticketId").value(ticketId));
        }

        @Test
        @DisplayName("An agent whose only queued run is a duty run gets that run, which names no ticket")
        void onlyADutyRunQueued_answersTheDutyRun() throws Exception {
            // Arrange: another agent has a queued duty run and no run on a ticket.
            String dutyAgentId = fireableAgent();
            String dutyAgentToken = issueMachineToken(dutyAgentId);
            String dutyRunId = insertDutyRun(dutyAgentId, AgentRunState.QUEUED);

            // Act: that agent's session asks for its next run.
            ResultActions nextRun = mockMvc.perform(asAgent(dutyAgentToken, get(AGENT_RUNS + "next"), null));

            // Assert: the session gets the duty run, without a ticket.
            nextRun.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(dutyRunId))
                    .andExpect(jsonPath("$.data.kind").value("DUTY"))
                    .andExpect(jsonPath("$.data.ticketId").doesNotExist());
        }
    }

    private ResultActions askPushAllowance(String token, String repository, String branch) throws Exception {
        return mockMvc.perform(asAgent(token, get(PUSH_ALLOWANCE).param("repository", repository)
                .param("branch", branch), null));
    }

    /** Asks for the push allowance as {@link #askPushAllowance(String, String, String)}, sending a session id. */
    private ResultActions askPushAllowance(String token, String repository, String branch, String sessionId)
            throws Exception {
        return mockMvc.perform(asAgent(token, get(PUSH_ALLOWANCE).param("repository", repository)
                .param("branch", branch).param("sessionId", sessionId), null));
    }

    /**
     * An OPEN pull request on {@link #BRANCH}, linked by a build run of the agent that succeeded, with the
     * repository as GitHub spells it and the given pushes used; returns its row id.
     */
    private String openPullRequestOf(String agentUserId, int pushesUsed) throws Exception {
        BuildRun build = queuedBuildRun(agentUserId);
        jdbcTemplate.update("UPDATE kaya.agent_runs SET state = 'SUCCEEDED'::kaya_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
        // A pull request number is unique per repository across every test class, so each test draws its own.
        int number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        return jdbcTemplate.queryForObject("""
                INSERT INTO kaya.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                      repository_full_name, number, url, head_branch, fix_runs_used)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, ?, ?)
                RETURNING id::text
                """, String.class, tenant.id(), build.ticketId(), build.planId(), build.runId(), GITHUB_SPELLING,
                number, "https://github.com/" + GITHUB_SPELLING + "/pull/" + number, BRANCH, pushesUsed);
    }

    /** The start, plan, journal, action proposal, ticket start, finish and fail of the run, with the given token. */
    private List<MockHttpServletRequestBuilder> agentCalls(String token) {
        return List.of(
                asAgent(token, post(AGENT_RUNS + runId + "/start"), startBody("session-other")),
                asAgent(token, post(AGENT_RUNS + runId + "/plan"), planBody()),
                asAgent(token, post(AGENT_RUNS + runId + "/journal"), journalBody()),
                asAgent(token, post(AGENT_RUNS + runId + "/action-proposals"), proposalBody()),
                asAgent(token, post(AGENT_RUNS + runId + "/ticket-starts"), ticketStartBody()),
                asAgent(token, post(AGENT_RUNS + runId + "/finish"), null),
                asAgent(token, post(AGENT_RUNS + runId + "/fail"), failBody()));
    }

    /**
     * The start, plan, journal, action proposal, ticket start, finish and fail of the run, called by the OWNER, the
     * agent's owner.
     */
    private List<MockHttpServletRequestBuilder> personCalls() {
        return List.of(
                in(tenant, post(AGENT_RUNS + runId + "/start"), ownerJwt(tenant), startBody("session-person")),
                in(tenant, post(AGENT_RUNS + runId + "/plan"), ownerJwt(tenant), planBody()),
                in(tenant, post(AGENT_RUNS + runId + "/journal"), ownerJwt(tenant), journalBody()),
                in(tenant, post(AGENT_RUNS + runId + "/action-proposals"), ownerJwt(tenant), proposalBody()),
                in(tenant, post(AGENT_RUNS + runId + "/ticket-starts"), ownerJwt(tenant), ticketStartBody()),
                in(tenant, post(AGENT_RUNS + runId + "/finish"), ownerJwt(tenant), null),
                in(tenant, post(AGENT_RUNS + runId + "/fail"), ownerJwt(tenant), failBody()));
    }
}
