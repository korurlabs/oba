package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 2. Third-party
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.agentwork.support.AgentWorkflowFixture;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.shrine.agent.service.AgentChatInputWriter;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The plan gate of an agent run end to end: the run's agent submits its plan on its machine token, people
 * decide it as plan feedback in Skills, and the decision queues the next run. Everything is the real
 * application; only the vendor client is a spy.
 *
 * What a plan gate protects: an approval lets an agent change a repository, so only a human ADMIN or OWNER
 * decides, never an agent credential and never a member; a decision queues exactly one run; and the
 * feedback on an agent's plan reaches the agent only through the brief of that run, never through the
 * session-start delivery of Skills plan feedback.
 */
class AgentPlanGateIT extends AbstractAgentRunIT {

    private static final String PLAN_DECIDED = "SKL_PLN_005";
    private static final String WORKFLOW_NOT_PUBLISHED = "SKL_AGW_026";
    private static final String PENDING_FEEDBACK = "/skills/delivery/plan-feedback";
    private static final String PLANS = "/skills/plans";
    private static final String ROLE_REFUSED = "GEN_SEC_003";
    private static final String GITHUB_REPOSITORY_NOT_FOUND = "SKL_AGW_041";
    private static final String REPOSITORY_NOT_OF_DUTY = "SKL_AGW_055";

    @Autowired
    private GithubClient githubClient;

    @Autowired
    private AgentChatInputWriter agentChatInputWriter;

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
        // An agent may plan a change only to a repository its organization keeps ACTIVE in Skills and that the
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

    /** Connects the GitHub repository to the tenant in Skills under its normalised remote, ACTIVE. */
    private void listActiveRepository(String repositoryFullName) {
        jdbcTemplate.update("""
                INSERT INTO skills.repositories (organization_id, name, remote_url, status)
                VALUES (?::uuid, ?, ?, 'ACTIVE'::repository_repository_status_enum)
                ON CONFLICT (organization_id, remote_url)
                DO UPDATE SET status = 'ACTIVE'::repository_repository_status_enum
                """, tenant.id(), repositoryFullName.substring(repositoryFullName.indexOf('/') + 1),
                "github.com/" + repositoryFullName);
    }

    private static String feedbackPath(String planId) {
        return "/skills/plans/" + planId + "/feedback";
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
        return count("SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = ?::skills_agent_run_kind_enum", ticketId, kind);
    }

    private String reviewState() {
        return jdbcTemplate.queryForObject("SELECT review_state::text FROM skills.plans WHERE id = ?::uuid",
                String.class, planId);
    }

    private void assertNoDecisionStored() {
        assertEquals(0L, count("SELECT count(*) FROM skills.plan_feedback WHERE plan_id = ?::uuid "
                + "AND decision <> 'COMMENT'::plan_plan_feedback_decision_enum", planId));
        assertEquals("OPEN", reviewState());
        assertEquals(0L, runsOfKind("BUILD"));
    }

    /**
     * The plan the run's agent submitted on its machine token is stored as an OPEN plan of kind AGENT on the ticket, in
     * the agent's name, at version 1, with one agent plan version that names the plan run and the repository.
     */
    @Test
    void submitPlan_runsAgentOnItsMachineToken_storesAnOpenAgentPlanOfTheTicket() {
        Map<String, Object> plan = jdbcTemplate.queryForMap("SELECT kind::text AS kind, ticket_id::text AS ticket_id, "
                + "user_id::text AS user_id, review_state::text AS review_state, latest_version_number "
                + "FROM skills.plans WHERE id = ?::uuid", planId);
        assertEquals("AGENT", plan.get("kind"));
        assertEquals(ticketId, plan.get("ticket_id"));
        assertEquals(agentId, plan.get("user_id"));
        assertEquals("OPEN", plan.get("review_state"));
        assertEquals(1, plan.get("latest_version_number"));
        assertEquals(1L, count("SELECT count(*) FROM skills.agent_plan_versions WHERE plan_id = ?::uuid "
                + "AND run_id = ?::uuid AND repository_full_name = ?", planId, planRunId, APPROVAL_REPOSITORY));
    }

    /**
     * Once the plan run finished, an ADMIN's approval sets the plan to APPROVED and queues one BUILD run of the agent
     * that builds the approved plan version.
     */
    @Test
    void approve_adminOfTheOrganization_queuesTheBuildRunOfTheApprovedVersion() throws Exception {
        finishPlanRun();

        decideAsAdmin("APPROVE", null).andExpect(status().is2xxSuccessful());

        assertEquals("APPROVED", reviewState());
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertEquals(1L, runsOfKind("BUILD")));
        assertEquals(1L, count("SELECT count(*) FROM skills.agent_runs r JOIN skills.agent_plan_versions v "
                + "ON v.id = r.plan_id WHERE r.ticket_id = ?::uuid AND r.kind = 'BUILD'::skills_agent_run_kind_enum "
                + "AND v.plan_id = ?::uuid AND r.agent_user_id = ?::uuid", ticketId, planId, agentId));
    }

    /**
     * A second approval of a plan that is already approved is refused with 409 SKL_PLN_005, and the ticket keeps its
     * one BUILD run, so a repeated decision never builds twice.
     */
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

    /**
     * An ADMIN's line comment followed by a change request sets the plan to CHANGES_REQUESTED and queues a second PLAN
     * run and no BUILD run. When that run starts, its brief lists the earlier version 1 with its review state and both
     * pieces of feedback in order: the comment with its lines, quote and reviewer, then the change request with its
     * comment. That earlier plan carries no state or decision comment field.
     */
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
        String replanRunId = jdbcTemplate.queryForObject("SELECT id::text FROM skills.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = 'PLAN'::skills_agent_run_kind_enum AND id <> ?::uuid", String.class, ticketId, planRunId);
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

    /**
     * An approval and a change request sent with the agent's token are refused with 403, and sent with its machine
     * token with 401. The plan stays OPEN with no decision and no BUILD run, since an approval lets an agent change a
     * repository and only a person gives it.
     */
    @Test
    void giveFeedback_agentTokenAndMachineToken_areRefusedAndDecideNothing() throws Exception {
        finishPlanRun();

        assertRefusedToAgentCredentials(agentToken, machineToken, () -> post(feedbackPath(planId)),
                decision("APPROVE", null));
        assertRefusedToAgentCredentials(agentToken, machineToken, () -> post(feedbackPath(planId)),
                decision("REQUEST_CHANGES", "no"));

        assertNoDecisionStored();
    }

    /**
     * A MEMBER's approval and change request are both refused with 403, and the plan stays OPEN with no decision and no
     * BUILD run, since only an ADMIN or OWNER decides a plan.
     */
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

    /**
     * A MEMBER who owns no agent of the plan cannot even comment on it: the comment is refused with 403 GEN_SEC_003 and
     * nothing is stored. Once the member owns the plan's agent, the same comment is stored and the plan stays OPEN.
     */
    @Test
    void giveFeedback_commentOfAMemberWhoOwnsNoAgentOfThePlan_isRefusedUntilTheMemberOwnsTheAgent() throws Exception {
        RequestPostProcessor member = jwtOf(tenant.member().getUser());

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), member, decision("COMMENT", "Why this file?")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ROLE_REFUSED));
        assertEquals(0L, count("SELECT count(*) FROM skills.plan_feedback WHERE plan_id = ?::uuid", planId));

        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                tenant.member().getUser().getId().toString(), agentId);
        mockMvc.perform(in(tenant, post(feedbackPath(planId)), member, decision("COMMENT", "Why this file?")))
                .andExpect(status().isCreated());
        assertEquals(1L, count("SELECT count(*) FROM skills.plan_feedback WHERE plan_id = ?::uuid "
                + "AND decision = 'COMMENT'::plan_plan_feedback_decision_enum", planId));
        assertEquals("OPEN", reviewState());
    }

    /**
     * A second agent's plan for a repository that is ACTIVE in Skills but not listed by the organization's GitHub App
     * installation is refused with 404 SKL_AGW_041. No plan version is stored for the ticket and the run stays RUNNING,
     * because being on the Skills list alone does not make a repository one the agent may change.
     */
    @Test
    void submitPlan_activeSkillsRepositoryOutsideTheGithubInstallation_isRefusedAndStoresNoPlan() throws Exception {
        // Recording a session adds a repository to the Skills list, the agent's own machine included.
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

        assertEquals(0L, count("SELECT count(*) FROM skills.agent_plan_versions WHERE ticket_id = ?::uuid",
                secondTicketId));
        assertEquals("RUNNING", run(secondRunId).get("state"));
    }

    @Test
    @DisplayName("A plan outside the repository of the duty that started the ticket is refused and not stored")
    void repositoryOtherThanTheStartingDutys_isRefusedAndStoresNoPlan() throws Exception {
        // Arrange
        // A duty that works in the approval repository started the ticket.
        startTheTicketByADutyOfTheApprovalRepository();
        // Another repository is open to agents too: ACTIVE in Skills and in the GitHub installation.
        String otherRepository = anotherRepositoryOpenToAgents();

        // Act: the running plan run submits a plan for the other repository.
        ResultActions answer = submitPlan(planRunId, otherRepository);

        // Assert
        // The refusal names no values.
        answer.andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(REPOSITORY_NOT_OF_DUTY))
                .andExpect(jsonPath("$.error.errorValues").doesNotExist());
        // The ticket keeps only the plan stored before, and the run may submit again.
        assertEquals(1L, storedPlanVersions());
        assertEquals("RUNNING", run(planRunId).get("state"));
    }

    @Test
    @DisplayName("A plan for the repository of the duty that started the ticket is stored")
    void repositoryOfTheStartingDuty_storesThePlan() throws Exception {
        // Arrange: a duty that works in the approval repository started the ticket.
        startTheTicketByADutyOfTheApprovalRepository();

        // Act: the running plan run submits a plan for that repository.
        ResultActions answer = submitPlan(planRunId, APPROVAL_REPOSITORY);

        // Assert: the plan is stored as the ticket's next version.
        answer.andExpect(status().isCreated());
        assertEquals(2L, storedPlanVersions());
    }

    @Test
    @DisplayName("A later plan run that names no duty is still held to the repository of the duty that started the ticket")
    void laterPlanRunOfATicketADutyStarted_isRefusedOutsideTheDutysRepository() throws Exception {
        // Arrange
        // A duty that works in the approval repository started the ticket.
        startTheTicketByADutyOfTheApprovalRepository();
        String otherRepository = anotherRepositoryOpenToAgents();
        // An admin asks for changes, which queues a second plan run.
        finishPlanRun();
        decideAsAdmin("REQUEST_CHANGES", "Keep the old lookup.").andExpect(status().is2xxSuccessful());
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertEquals(2L, runsOfKind("PLAN")));
        String laterRunId = jdbcTemplate.queryForObject("SELECT id::text FROM skills.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = 'PLAN'::skills_agent_run_kind_enum AND id <> ?::uuid", String.class, ticketId, planRunId);
        awaitFired(laterRunId);
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + laterRunId + "/start"),
                        "{\"sessionId\":\"session-later\"}"))
                .andExpect(status().isOk());
        // The second run itself names no duty.
        assertNull(jdbcTemplate.queryForObject("SELECT started_by_duty_id FROM skills.agent_runs WHERE id = ?::uuid",
                UUID.class, laterRunId));

        // Act: the second run submits a plan for the other repository.
        ResultActions answer = submitPlan(laterRunId, otherRepository);

        // Assert: the plan is refused and not stored.
        answer.andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value(REPOSITORY_NOT_OF_DUTY));
        assertEquals(1L, storedPlanVersions());
    }

    // Marks the plan run of the setup as started by a new ACTIVE duty that works in the approval repository.
    private void startTheTicketByADutyOfTheApprovalRepository() {
        UUID organizationId = tenant.organization().getId();
        UUID approvalRepositoryId = jdbcTemplate.queryForObject(
                "SELECT id FROM skills.repositories WHERE organization_id = ? AND remote_url = ?", UUID.class,
                organizationId, "github.com/" + APPROVAL_REPOSITORY);
        UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, UUID.fromString(agentId),
                tenant.admin().getUser().getId(), DutyStatus.ACTIVE, approvalRepositoryId);
        jdbcTemplate.update("UPDATE skills.agent_runs SET started_by_duty_id = ? WHERE id = ?::uuid", dutyId, planRunId);
    }

    // Opens a second repository to agents, ACTIVE in Skills and listed by the GitHub installation; returns its name.
    private String anotherRepositoryOpenToAgents() {
        String otherRepository = "korurlabs/other-" + uniqueSuffix().substring(0, 8);
        listActiveRepository(otherRepository);
        doReturn(List.of(new GithubRepositoryPayload(1L, APPROVAL_REPOSITORY, true),
                new GithubRepositoryPayload(2L, otherRepository, true))).when(githubClient).listRepositories();
        return otherRepository;
    }

    private ResultActions submitPlan(String runId, String repository) throws Exception {
        return mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/plan"),
                "{\"repository\":\"" + repository + "\",\"content\":\"# Plan\",\"fileScope\":[\"src/\"]}"));
    }

    private long storedPlanVersions() {
        return count("SELECT count(*) FROM skills.agent_plan_versions WHERE ticket_id = ?::uuid", ticketId);
    }

    /**
     * For a MEMBER who owns no agent of the plan, the plan list leaves the plan out, the AGENT plan list is empty and
     * the filters do not offer the agent. Reading the plan, its version 1 or that version's diff is refused with 403
     * GEN_SEC_003.
     */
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

    /**
     * A MEMBER who owns the plan's agent finds the plan in the AGENT plan list, reads the plan and the content of its
     * version 1, and finds the agent in the filters.
     */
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

    /**
     * An ADMIN, who does not own the agent, finds the plan in the AGENT plan list with its ticket's key and board,
     * reads the plan and the diff of its version 1, and finds the agent in the filters.
     */
    @Test
    void readPlans_adminOfTheOrganization_listsAndReadsIt() throws Exception {
        RequestPostProcessor admin = jwtOf(tenant.admin().getUser());

        String ticketKey = jdbcTemplate.queryForObject("SELECT key FROM kazan.tickets WHERE id = ?::uuid",
                String.class, ticketId);

        mockMvc.perform(in(tenant, get(PLANS).param("kind", "AGENT"), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(planId)))
                .andExpect(jsonPath("$.data[?(@.id=='" + planId + "')].ticketKey").value(hasItem(ticketKey)))
                .andExpect(jsonPath("$.data[?(@.id=='" + planId + "')].ticketBoardId").value(hasItem(boardId)));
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

    /**
     * An ADMIN who decides the agent plan reads on its page what a person asked of the agent about the ticket, with
     * the author's name, the text and the time, so the decision rests on the text the next plan run reads.
     */
    @Test
    void readPlan_ticketWithChatInput_showsTheInputToTheAdmin() throws Exception {
        agentChatInputWriter.keep(tenant.owner().getUser(), tenant.organization().getId(), UUID.fromString(ticketId),
                UUID.randomUUID(), "Use the existing helper.");

        mockMvc.perform(in(tenant, get(PLANS + "/" + planId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chatInputs.length()").value(1))
                .andExpect(jsonPath("$.data.chatInputs[0].text").value("Use the existing helper."))
                .andExpect(jsonPath("$.data.chatInputs[0].authorName").isNotEmpty())
                .andExpect(jsonPath("$.data.chatInputs[0].givenAt").isNotEmpty());
    }

    /**
     * A change request on an agent plan is not returned by the pending plan feedback of a session of the agent's
     * machine, even when that session is the plan's latest, and it stays undelivered. The feedback on an agent's plan
     * reaches the agent only through the brief of its next run.
     */
    @Test
    void getPendingPlanFeedback_agentPlanOfAnAgentSession_doesNotReturnTheAgentPlanFeedback() throws Exception {
        finishPlanRun();
        // A session of the agent's machine is the latest session of the plan, which is what would make a
        // plan of any other kind deliverable to that session.
        String sessionId = "agent-plan-" + uniqueSuffix();
        String sessionRowId = jdbcTemplate.queryForObject("""
                INSERT INTO skills.sessions (organization_id, repository_id, machine_id, session_id, title, started_at,
                                           last_event_at, user_id)
                SELECT p.organization_id, p.repository_id, m.id, ?, 'agent session', now(), now(), p.user_id
                FROM skills.plans p JOIN skills.machines m ON m.user_id = p.user_id
                WHERE p.id = ?::uuid
                RETURNING id::text
                """, String.class, sessionId, planId);
        jdbcTemplate.update("UPDATE skills.plans SET latest_session_id = ?::uuid WHERE id = ?::uuid",
                sessionRowId, planId);
        decideAsAdmin("REQUEST_CHANGES", "Split it in two.").andExpect(status().is2xxSuccessful());
        assertEquals(1L, count("SELECT count(*) FROM skills.plan_feedback WHERE plan_id = ?::uuid "
                + "AND delivered_at IS NULL", planId));

        mockMvc.perform(asAgent(machineToken, get(PENDING_FEEDBACK).param("sessionId", sessionId), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        assertEquals(1L, count("SELECT count(*) FROM skills.plan_feedback WHERE plan_id = ?::uuid "
                + "AND delivered_at IS NULL", planId));
    }

    // A plan run picks its repository only when it submits the plan, so one active repository whose release
    // delivers the plan workflow lets it start, even while another has no release yet.
    /**
     * A plan run starts while another ACTIVE repository of the organization has no release, and the start names the
     * plan workflow path .agents/workflows/agent-run-plan.md.
     */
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
    /**
     * When the newest release of the organization's repository delivers only the build and fix workflows, starting a
     * plan run is refused with 409 SKL_AGW_026 naming the plan workflow, and the run is stored FAILED with the reason
     * that the workflow is not published.
     */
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
     * A drill plan with an empty file scope shares no file with any ticket: its build is queued without waiting
     * while another ticket builds README.md, and the next build of a ticket on README.md does not wait for the
     * drill's open build either.
     */
    @Test
    void approve_drillPlanWithEmptyScope_neitherWaitsForABuildOfReadmeNorHoldsBackTheNextOne() throws Exception {
        // Arrange: another ticket whose approved plan builds README.md and whose BUILD run is open.
        String readmeTicketId = approvedReadmePlanTicket();
        String readmeBuildId = buildRunOf(readmeTicketId);
        assertNull(waitingFor(readmeBuildId));
        // Arrange: the ticket of the submitted plan is a drill and its plan names no file.
        jdbcTemplate.update("""
                UPDATE kazan.tickets
                SET type = 'DRILL'::kazan_ticket_type_enum, drill_type = 'CHAOS_EXPERIMENT'::kazan_ticket_drill_type_enum,
                    drill_hypothesis = 'h', drill_scope = 's', drill_allowed_faults = 'f', drill_abort_conditions = 'a',
                    drill_rollback = 'r'
                WHERE id = ?::uuid
                """, ticketId);
        jdbcTemplate.update("UPDATE skills.agent_plan_versions SET file_scope = '{}' WHERE plan_id = ?::uuid", planId);
        finishPlanRun();

        // Act: an admin approves the drill plan while the README.md build is still open.
        decideAsAdmin("APPROVE", null).andExpect(status().is2xxSuccessful());

        // Assert: the drill build is queued and waits for no ticket.
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertEquals(1L, runsOfKind("BUILD")));
        assertNull(waitingFor(buildRunOf(ticketId)));
        assertEquals(0L, agentCommentsContaining(ticketId, agentId, "Build waits for"));

        // Act: the README.md build ends, and another ticket's plan on README.md is approved while the drill builds.
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", readmeBuildId);
        String nextTicketId = approvedReadmePlanTicket();

        // Assert: that build does not wait for the drill.
        assertNull(waitingFor(buildRunOf(nextTicketId)));
    }

    /**
     * Submits a plan naming only README.md for a new ticket of a new agent and has an ADMIN approve it; returns the
     * ticket once its BUILD run is queued.
     */
    private String approvedReadmePlanTicket() throws Exception {
        String readmeAgentId = fireableAgent();
        String readmeMachineToken = issueMachineToken(readmeAgentId);
        String readmeTicketId = createTicket(readmeAgentId);
        String readmeRunId = runIdOf(readmeTicketId, readmeAgentId);
        awaitFired(readmeRunId);
        mockMvc.perform(asAgent(readmeMachineToken, post(AGENT_RUNS + readmeRunId + "/start"),
                        "{\"sessionId\":\"session-readme\"}"))
                .andExpect(status().isOk());
        String readmePlanId = read(mockMvc.perform(asAgent(readmeMachineToken, post(AGENT_RUNS + readmeRunId + "/plan"),
                        "{\"repository\":\"" + APPROVAL_REPOSITORY + "\",\"content\":\"# Plan\","
                                + "\"fileScope\":[\"README.md\"]}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.planId");
        mockMvc.perform(asAgent(readmeMachineToken, post(AGENT_RUNS + readmeRunId + "/finish"), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, post(feedbackPath(readmePlanId)), jwtOf(tenant.admin().getUser()),
                        decision("APPROVE", null)))
                .andExpect(status().is2xxSuccessful());
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertEquals(1L, count(
                "SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?::uuid "
                        + "AND kind = 'BUILD'::skills_agent_run_kind_enum", readmeTicketId)));
        return readmeTicketId;
    }

    private String buildRunOf(String buildTicketId) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM skills.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = 'BUILD'::skills_agent_run_kind_enum", String.class, buildTicketId);
    }

    private String waitingFor(String buildRunId) {
        return jdbcTemplate.queryForObject("SELECT waiting_for_ticket_id::text FROM skills.agent_runs "
                + "WHERE id = ?::uuid", String.class, buildRunId);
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
