package com.korur.oba.apps.kaya.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kaya.agentwork.support.AgentWorkflowFixture;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The plan gate of an agent run end to end: the run's agent submits its plan on its machine token, people
 * decide it as plan feedback in Kaya, and the decision queues the next run. Everything is the real
 * application; only the vendor client is a spy.
 *
 * What a plan gate protects: an approval lets an agent change a repository, so only a human ADMIN or OWNER
 * decides, never an agent credential and never a member; a decision queues exactly one run; and the
 * feedback on an agent's plan reaches the agent only through the brief of that run, never through the
 * session-start delivery of Kaya plan feedback.
 */
class AgentPlanGateIT extends AbstractAgentRunIT {

    private static final String PLAN_DECIDED = "KAY_PLN_005";
    private static final String WORKFLOW_NOT_PUBLISHED = "KAY_AGW_026";
    private static final String PENDING_FEEDBACK = "/kaya/delivery/plan-feedback";
    private static final String PLANS = "/kaya/plans";
    private static final String ROLE_REFUSED = "GEN_SEC_003";
    private static final String GITHUB_REPOSITORY_NOT_FOUND = "KAY_AGW_041";

    @Autowired
    private GithubClient githubClient;

    private String agentId;
    private String agentToken;
    private String machineToken;
    private String ticketId;
    private String planRunId;
    private String planId;
    private String secondAgentId;
    private String secondMachineToken;

    @BeforeEach
    void setUpSubmittedPlan() throws Exception {
        // An agent may plan a change only to a repository its organization keeps ACTIVE in Kaya and that the
        // organization's GitHub App installation lists.
        listActiveRepository(APPROVAL_REPOSITORY);
        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        doReturn(List.of(new GithubRepositoryPayload(1L, APPROVAL_REPOSITORY, true)))
                .when(githubClient).listRepositories();
        agentId = fireableAgent();
        agentToken = issueToken(tenant, agentId);
        machineToken = issueMachineToken(agentId);
        ticketId = createTicket(agentId);
        planRunId = runIdOf(ticketId, agentId);
        awaitFired(planRunId);
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + planRunId + "/start"),
                        "{\"sessionId\":\"session-plan\"}"))
                .andExpect(status().isOk());
        planId = read(mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + planRunId + "/plan"),
                        "{\"repository\":\"" + APPROVAL_REPOSITORY + "\",\"content\":\"# Plan\\nChange the lookup.\","
                                + "\"fileScope\":[\"backend/src/\"]}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.planId");
    }

    /** Connects the GitHub repository to the tenant in Kaya under its normalised remote, ACTIVE. */
    private void listActiveRepository(String repositoryFullName) {
        jdbcTemplate.update("""
                INSERT INTO kaya.repositories (organization_id, name, remote_url, status)
                VALUES (?::uuid, ?, ?, 'ACTIVE'::repository_repository_status_enum)
                ON CONFLICT (organization_id, remote_url)
                DO UPDATE SET status = 'ACTIVE'::repository_repository_status_enum
                """, tenant.id(), repositoryFullName.substring(repositoryFullName.indexOf('/') + 1),
                "github.com/" + repositoryFullName);
    }

    private static String feedbackPath(String planId) {
        return "/kaya/plans/" + planId + "/feedback";
    }

    private static String decision(String decision, String comment) {
        String commentField = comment == null ? "" : ",\"comment\":\"" + comment + "\"";
        return "{\"versionNumber\":1,\"decision\":\"" + decision + "\"" + commentField + "}";
    }

    private ResultActions decideAsAdmin(String decision, String comment) throws Exception {
        return mockMvc.perform(in(tenant, post(feedbackPath(planId)), jwtOf(tenant.admin().getUser()),
                decision(decision, comment)));
    }

    /** The plan run ends once its plan is submitted, so a decision can queue the next run. */
    private void finishPlanRun() throws Exception {
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + planRunId + "/finish"), null))
                .andExpect(status().isOk());
    }

    private long runsOfKind(String kind) {
        return count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = ?::kaya_agent_run_kind_enum", ticketId, kind);
    }

    private String reviewState() {
        return jdbcTemplate.queryForObject("SELECT review_state::text FROM kaya.plans WHERE id = ?::uuid",
                String.class, planId);
    }

    private void assertNoDecisionStored() {
        assertEquals(0L, count("SELECT count(*) FROM kaya.plan_feedback WHERE plan_id = ?::uuid "
                + "AND decision <> 'COMMENT'::plan_plan_feedback_decision_enum", planId));
        assertEquals("OPEN", reviewState());
        assertEquals(0L, runsOfKind("BUILD"));
    }

    @Test
    void submitPlan_runsAgentOnItsMachineToken_storesAnOpenAgentPlanOfTheTicket() {
        Map<String, Object> plan = jdbcTemplate.queryForMap("SELECT kind::text AS kind, ticket_id::text AS ticket_id, "
                + "user_id::text AS user_id, review_state::text AS review_state, latest_version_number "
                + "FROM kaya.plans WHERE id = ?::uuid", planId);
        assertEquals("AGENT", plan.get("kind"));
        assertEquals(ticketId, plan.get("ticket_id"));
        assertEquals(agentId, plan.get("user_id"));
        assertEquals("OPEN", plan.get("review_state"));
        assertEquals(1, plan.get("latest_version_number"));
        assertEquals(1L, count("SELECT count(*) FROM kaya.agent_plan_versions WHERE plan_id = ?::uuid "
                + "AND run_id = ?::uuid AND repository_full_name = ?", planId, planRunId, APPROVAL_REPOSITORY));
    }

    @Test
    void approve_adminOfTheOrganization_queuesTheBuildRunOfTheApprovedVersion() throws Exception {
        finishPlanRun();

        decideAsAdmin("APPROVE", null).andExpect(status().is2xxSuccessful());

        assertEquals("APPROVED", reviewState());
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertEquals(1L, runsOfKind("BUILD")));
        assertEquals(1L, count("SELECT count(*) FROM kaya.agent_runs r JOIN kaya.agent_plan_versions v "
                + "ON v.id = r.plan_id WHERE r.ticket_id = ?::uuid AND r.kind = 'BUILD'::kaya_agent_run_kind_enum "
                + "AND v.plan_id = ?::uuid AND r.agent_user_id = ?::uuid", ticketId, planId, agentId));
    }

    @Test
    void approve_decisionGivenTwice_isRefusedAndQueuesOneBuildRun() throws Exception {
        finishPlanRun();
        decideAsAdmin("APPROVE", null).andExpect(status().is2xxSuccessful());
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertEquals(1L, runsOfKind("BUILD")));

        decideAsAdmin("APPROVE", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(PLAN_DECIDED));

        assertEquals(1L, runsOfKind("BUILD"));
    }

    @Test
    void requestChanges_adminOfTheOrganization_queuesAPlanRunWhoseBriefCarriesAllFeedback() throws Exception {
        finishPlanRun();
        mockMvc.perform(in(tenant, post(feedbackPath(planId)), jwtOf(tenant.admin().getUser()),
                        "{\"versionNumber\":1,\"decision\":\"COMMENT\",\"comment\":\"Name the lookup.\","
                                + "\"lineStart\":2,\"lineEnd\":2,\"quote\":\"Change the lookup.\"}"))
                .andExpect(status().is2xxSuccessful());

        decideAsAdmin("REQUEST_CHANGES", "Keep the old lookup for the API clients.")
                .andExpect(status().is2xxSuccessful());

        assertEquals("CHANGES_REQUESTED", reviewState());
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertEquals(2L, runsOfKind("PLAN")));
        assertEquals(0L, runsOfKind("BUILD"));
        String replanRunId = jdbcTemplate.queryForObject("SELECT id::text FROM kaya.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = 'PLAN'::kaya_agent_run_kind_enum AND id <> ?::uuid", String.class, ticketId, planRunId);
        awaitFired(replanRunId);

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + replanRunId + "/start"),
                        "{\"sessionId\":\"session-replan\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("PLAN"))
                .andExpect(jsonPath("$.data.earlierPlans.length()").value(1))
                .andExpect(jsonPath("$.data.earlierPlans[0].versionNumber").value(1))
                .andExpect(jsonPath("$.data.earlierPlans[0].reviewState").value("CHANGES_REQUESTED"))
                .andExpect(jsonPath("$.data.earlierPlans[0].feedback.length()").value(2))
                .andExpect(jsonPath("$.data.earlierPlans[0].feedback[0].decision").value("COMMENT"))
                .andExpect(jsonPath("$.data.earlierPlans[0].feedback[0].comment").value("Name the lookup."))
                .andExpect(jsonPath("$.data.earlierPlans[0].feedback[0].lineStart").value(2))
                .andExpect(jsonPath("$.data.earlierPlans[0].feedback[0].lineEnd").value(2))
                .andExpect(jsonPath("$.data.earlierPlans[0].feedback[0].quote").value("Change the lookup."))
                .andExpect(jsonPath("$.data.earlierPlans[0].feedback[0].reviewer.id")
                        .value(tenant.admin().getUser().getId().toString()))
                .andExpect(jsonPath("$.data.earlierPlans[0].feedback[1].decision").value("REQUEST_CHANGES"))
                .andExpect(jsonPath("$.data.earlierPlans[0].feedback[1].comment")
                        .value("Keep the old lookup for the API clients."))
                .andExpect(jsonPath("$.data.earlierPlans[0].state").doesNotExist())
                .andExpect(jsonPath("$.data.earlierPlans[0].decisionComment").doesNotExist());
    }

    @Test
    void giveFeedback_agentTokenAndMachineToken_areRefusedAndDecideNothing() throws Exception {
        finishPlanRun();

        assertRefusedToAgentCredentials(agentToken, machineToken, () -> post(feedbackPath(planId)),
                decision("APPROVE", null));
        assertRefusedToAgentCredentials(agentToken, machineToken, () -> post(feedbackPath(planId)),
                decision("REQUEST_CHANGES", "no"));

        assertNoDecisionStored();
    }

    @Test
    void giveFeedback_memberOfTheOrganization_isRefusedAndDecidesNothing() throws Exception {
        finishPlanRun();

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), jwtOf(tenant.member().getUser()),
                        decision("APPROVE", null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, post(feedbackPath(planId)), jwtOf(tenant.member().getUser()),
                        decision("REQUEST_CHANGES", "no")))
                .andExpect(status().isForbidden());

        assertNoDecisionStored();
    }

    @Test
    void giveFeedback_commentOfAMemberWhoOwnsNoAgentOfThePlan_isRefusedUntilTheMemberOwnsTheAgent() throws Exception {
        RequestPostProcessor member = jwtOf(tenant.member().getUser());

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), member, decision("COMMENT", "Why this file?")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ROLE_REFUSED));
        assertEquals(0L, count("SELECT count(*) FROM kaya.plan_feedback WHERE plan_id = ?::uuid", planId));

        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                tenant.member().getUser().getId().toString(), agentId);
        mockMvc.perform(in(tenant, post(feedbackPath(planId)), member, decision("COMMENT", "Why this file?")))
                .andExpect(status().isCreated());
        assertEquals(1L, count("SELECT count(*) FROM kaya.plan_feedback WHERE plan_id = ?::uuid "
                + "AND decision = 'COMMENT'::plan_plan_feedback_decision_enum", planId));
        assertEquals("OPEN", reviewState());
    }

    @Test
    void submitPlan_activeKayaRepositoryOutsideTheGithubInstallation_isRefusedAndStoresNoPlan() throws Exception {
        // Recording a session adds a repository to the Kaya list, the agent's own machine included.
        String elsewhere = "korurlabs/elsewhere-" + uniqueSuffix().substring(0, 8);
        listActiveRepository(elsewhere);
        String secondTicketId = createTicket(createSecondAgent());
        String secondRunId = runIdOf(secondTicketId, secondAgentId);
        awaitFired(secondRunId);
        mockMvc.perform(asAgent(secondMachineToken, post(AGENT_RUNS + secondRunId + "/start"),
                        "{\"sessionId\":\"session-elsewhere\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(asAgent(secondMachineToken, post(AGENT_RUNS + secondRunId + "/plan"),
                        "{\"repository\":\"" + elsewhere + "\",\"content\":\"# Plan\",\"fileScope\":[\"src/\"]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(GITHUB_REPOSITORY_NOT_FOUND));

        assertEquals(0L, count("SELECT count(*) FROM kaya.agent_plan_versions WHERE ticket_id = ?::uuid",
                secondTicketId));
        assertEquals("RUNNING", run(secondRunId).get("state"));
    }

    @Test
    void readPlans_memberWhoOwnsNoAgentOfThePlan_listOmitsItAndEveryReadIsRefused() throws Exception {
        RequestPostProcessor member = jwtOf(tenant.member().getUser());

        mockMvc.perform(in(tenant, get(PLANS).param("amount", "100"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(planId))));
        mockMvc.perform(in(tenant, get(PLANS).param("kind", "AGENT"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, get(PLANS + "/filters"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.users[*].id").value(not(hasItem(agentId))));
        for (String path : new String[] {PLANS + "/" + planId, PLANS + "/" + planId + "/versions/1",
                PLANS + "/" + planId + "/versions/1/diff"}) {
            mockMvc.perform(in(tenant, get(path), member, null))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value(ROLE_REFUSED));
        }
    }

    @Test
    void readPlans_memberWhoOwnsThePlansAgent_listsAndReadsIt() throws Exception {
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                tenant.member().getUser().getId().toString(), agentId);
        RequestPostProcessor member = jwtOf(tenant.member().getUser());

        mockMvc.perform(in(tenant, get(PLANS).param("kind", "AGENT"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(planId)));
        mockMvc.perform(in(tenant, get(PLANS + "/" + planId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(planId));
        mockMvc.perform(in(tenant, get(PLANS + "/" + planId + "/versions/1"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value("# Plan\nChange the lookup."));
        mockMvc.perform(in(tenant, get(PLANS + "/filters"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.users[*].id").value(hasItem(agentId)));
    }

    @Test
    void readPlans_adminOfTheOrganization_listsAndReadsIt() throws Exception {
        RequestPostProcessor admin = jwtOf(tenant.admin().getUser());

        mockMvc.perform(in(tenant, get(PLANS).param("kind", "AGENT"), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(planId)));
        mockMvc.perform(in(tenant, get(PLANS + "/" + planId), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(planId));
        mockMvc.perform(in(tenant, get(PLANS + "/" + planId + "/versions/1/diff"), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.number").value(1));
        mockMvc.perform(in(tenant, get(PLANS + "/filters"), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.users[*].id").value(hasItem(agentId)));
    }

    @Test
    void getPendingPlanFeedback_agentPlanOfAnAgentSession_doesNotReturnTheAgentPlanFeedback() throws Exception {
        finishPlanRun();
        // A session of the agent's machine is the latest session of the plan, which is what would make a
        // plan of any other kind deliverable to that session.
        String sessionId = "agent-plan-" + uniqueSuffix();
        String sessionRowId = jdbcTemplate.queryForObject("""
                INSERT INTO kaya.sessions (organization_id, repository_id, machine_id, session_id, title, started_at,
                                           last_event_at, user_id)
                SELECT p.organization_id, p.repository_id, m.id, ?, 'agent session', now(), now(), p.user_id
                FROM kaya.plans p JOIN kaya.machines m ON m.user_id = p.user_id
                WHERE p.id = ?::uuid
                RETURNING id::text
                """, String.class, sessionId, planId);
        jdbcTemplate.update("UPDATE kaya.plans SET latest_session_id = ?::uuid WHERE id = ?::uuid",
                sessionRowId, planId);
        decideAsAdmin("REQUEST_CHANGES", "Split it in two.").andExpect(status().is2xxSuccessful());
        assertEquals(1L, count("SELECT count(*) FROM kaya.plan_feedback WHERE plan_id = ?::uuid "
                + "AND delivered_at IS NULL", planId));

        mockMvc.perform(asAgent(machineToken, get(PENDING_FEEDBACK).param("sessionId", sessionId), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        assertEquals(1L, count("SELECT count(*) FROM kaya.plan_feedback WHERE plan_id = ?::uuid "
                + "AND delivered_at IS NULL", planId));
    }

    // A plan run picks its repository only when it submits the plan, so one active repository whose release
    // delivers the plan workflow lets it start, even while another has no release yet.
    @Test
    void startRun_planRunWhileAnotherRepositoryHasNoRelease_startsAndNamesTheWorkflowPath() throws Exception {
        listActiveRepository("korurlabs/unreleased-" + uniqueSuffix());
        String secondTicketId = createTicket(createSecondAgent());
        String secondRunId = runIdOf(secondTicketId, secondAgentId);
        awaitFired(secondRunId);

        mockMvc.perform(asAgent(secondMachineToken, post(AGENT_RUNS + secondRunId + "/start"),
                        "{\"sessionId\":\"session-pack\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.workflowPath").value(".agents/workflows/agent-run-plan.md"));
    }

    // The session receives the newest release of its repository, so an older release that delivered the
    // workflow does not count.
    @Test
    void startRun_newestReleaseWithoutThePlanWorkflow_failsTheRunWithWorkflowNotPublished() throws Exception {
        String secondTicketId = createTicket(createSecondAgent());
        String secondRunId = runIdOf(secondTicketId, secondAgentId);
        awaitFired(secondRunId);
        AgentWorkflowFixture.publish(jdbcTemplate, UUID.fromString(tenant.id()),
                UUID.fromString(ownerUserId(tenant)),
                List.of(AgentWorkflowConstant.WORKFLOW_BUILD, AgentWorkflowConstant.WORKFLOW_FIX));

        mockMvc.perform(asAgent(secondMachineToken, post(AGENT_RUNS + secondRunId + "/start"),
                        "{\"sessionId\":\"session-missing\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(WORKFLOW_NOT_PUBLISHED))
                .andExpect(jsonPath("$.error.errorValues.workflow").value(AgentWorkflowConstant.WORKFLOW_PLAN));

        Map<String, Object> stored = run(secondRunId);
        assertEquals("FAILED", stored.get("state"));
        assertEquals(AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED, stored.get("failure_reason"));
    }

    /**
     * A second agent with its own machine, whose first plan run starts after the test changed the releases;
     * the first agent's plan run was started in setup under the original release.
     */
    private String createSecondAgent() throws Exception {
        secondAgentId = fireableAgent();
        secondMachineToken = issueMachineToken(secondAgentId);
        return secondAgentId;
    }
}
