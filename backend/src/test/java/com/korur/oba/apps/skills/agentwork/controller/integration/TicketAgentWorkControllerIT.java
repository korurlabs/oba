package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

// 2. Third-party
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.support.AgentPlanFixture;
import com.korur.oba.apps.skills.agentwork.service.AgentRunSweepService;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TicketAgentWorkControllerIT extends AbstractAgentRunIT {

    private static final String SHARED_DIRECTORY = "backend/src/";

    @Autowired
    private AgentRunSweepService agentRunSweepService;

    private String agentId;
    private String agentToken;
    private String machineToken;

    @BeforeEach
    void setUpAgent() throws Exception {
        agentId = fireableAgent();
        agentToken = issueToken(tenant, agentId);
        machineToken = issueMachineToken(agentId);
    }

    private String ticketPath(String ticketId) {
        return ticketRunsPath(ticketId);
    }

    /** The route on which people give feedback on any Skills plan, an agent's plan included. */
    private static String feedbackPath(String planId) {
        return "/skills/plans/" + planId + "/feedback";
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
        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/" + runId + "/cancel"), ownerJwt(tenant),
                        null))
                .andExpect(status().isOk());
        return ticketId;
    }

    /**
     * A version of the ticket's AGENT plan in the approval repository, written by the ticket's plan run and
     * not yet decided. Version 1 creates the Skills plan, a later one is added to it.
     */
    private AgentPlanFixture.Stored proposedPlan(String ticketId, int versionNumber, String... fileScope) {
        UUID run = UUID.fromString(jdbcTemplate.queryForObject("""
                SELECT id::text FROM skills.agent_runs WHERE ticket_id = ?::uuid
                ORDER BY created_at ASC LIMIT 1
                """, String.class, ticketId));
        UUID organization = UUID.fromString(tenant.id());
        UUID ticket = UUID.fromString(ticketId);
        UUID agent = UUID.fromString(agentId);
        if (versionNumber == 1) {
            return AgentPlanFixture.insert(jdbcTemplate, organization, ticket, agent, run, APPROVAL_REPOSITORY,
                    "b".repeat(64), AgentPlanFixture.Decision.NONE, null, fileScope);
        }
        UUID planId = jdbcTemplate.queryForObject("SELECT id FROM skills.plans WHERE ticket_id = ?", UUID.class,
                ticket);
        return AgentPlanFixture.addVersion(jdbcTemplate, organization, ticket, agent, run, planId, versionNumber,
                APPROVAL_REPOSITORY, "b".repeat(64), fileScope);
    }

    /** The review state of the Skills plan and the person and words of its newest decision. */
    private Map<String, Object> plan(String planId) {
        return jdbcTemplate.queryForMap("""
                SELECT p.review_state::text AS state,
                       (SELECT f.reviewer_id::text FROM skills.plan_feedback f WHERE f.plan_id = p.id
                        AND f.decision <> 'COMMENT'::plan_plan_feedback_decision_enum
                        ORDER BY f.created_at DESC LIMIT 1) AS decided_by,
                       (SELECT f.comment FROM skills.plan_feedback f WHERE f.plan_id = p.id
                        AND f.decision <> 'COMMENT'::plan_plan_feedback_decision_enum
                        ORDER BY f.created_at DESC LIMIT 1) AS decision_comment
                FROM skills.plans p WHERE p.id = ?::uuid
                """, planId);
    }

    private long runsOfKind(String ticketId, String kind) {
        return count("SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = ?::skills_agent_run_kind_enum", ticketId, kind);
    }

    private void awaitRunsOfKind(String ticketId, String kind, long expected) {
        Awaitility.await().atMost(Duration.ofSeconds(15)).until(() -> runsOfKind(ticketId, kind) == expected);
    }

    private void assertStillProposed(String planId) {
        Map<String, Object> stored = plan(planId);
        assertEquals("OPEN", stored.get("state"));
        assertNull(stored.get("decided_by"));
    }

    // ---------- decision ----------

    /**
     * The organization's owner approves version 1, the newest version of the ticket's agent plan: the answer is 201
     * with the decision and the version, the plan reads APPROVED with the owner as its decider, and one BUILD run is
     * queued on that plan version without waiting for another ticket.
     */
    @Test
    void decidePlan_ownerApprovesNewestVersion_storesTheDecisionAndQueuesABuildOnThePlan() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        AgentPlanFixture.Stored stored = proposedPlan(ticketId, 1, "frontend/");
        String planId = stored.planId().toString();

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), ownerJwt(tenant), decision(1, "APPROVE", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.decision").value("APPROVE"))
                .andExpect(jsonPath("$.data.versionNumber").value(1));

        assertEquals("APPROVED", plan(planId).get("state"));
        assertEquals(ownerUserId(tenant), plan(planId).get("decided_by"));
        awaitRunsOfKind(ticketId, "BUILD", 1L);
        assertEquals(1L, count("SELECT count(*) FROM skills.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = 'BUILD' AND plan_id = ?::uuid AND waiting_for_ticket_id IS NULL", ticketId,
                stored.agentPlanVersionId().toString()));
    }

    /**
     * The owner sends version 1 back with a comment: the answer is 201 with REQUEST_CHANGES, the plan reads
     * CHANGES_REQUESTED and keeps the comment, and a second PLAN run is queued so the agent plans again.
     */
    @Test
    void decidePlan_requestChangesWithComment_queuesANewPlanRunAndKeepsTheComment() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/").planId().toString();

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), ownerJwt(tenant),
                        decision(1, "REQUEST_CHANGES", "Keep the public signature.")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.decision").value("REQUEST_CHANGES"));

        assertEquals("CHANGES_REQUESTED", plan(planId).get("state"));
        assertEquals("Keep the public signature.", plan(planId).get("decision_comment"));
        awaitRunsOfKind(ticketId, "PLAN", 2L);
    }

    /**
     * Sending the plan back without a comment answers 422 SKL_PLN_002, since only an approval may come without one, and
     * the plan stays open and undecided.
     */
    @Test
    void decidePlan_requestChangesWithoutComment_answers422AndLeavesThePlanUnchanged() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/").planId().toString();

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), ownerJwt(tenant),
                        decision(1, "REQUEST_CHANGES", null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_PLN_002"));

        assertStillProposed(planId);
    }

    /**
     * Approving version 1 after version 2 was proposed answers 409 SKL_PLN_001, since only the newest version of a plan
     * is decided, and the plan stays open and undecided.
     */
    @Test
    void decidePlan_olderVersion_answers409AndLeavesThePlanUnchanged() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/").planId().toString();
        proposedPlan(ticketId, 2, "frontend/");

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), ownerJwt(tenant), decision(1, "APPROVE", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_PLN_001"));

        assertStillProposed(planId);
    }

    /**
     * Sending back a plan the owner already approved answers 409 SKL_PLN_005: the plan stays APPROVED and the ticket
     * keeps its single BUILD run.
     */
    @Test
    void decidePlan_planAlreadyDecided_answers409AndQueuesNoSecondBuild() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/").planId().toString();
        mockMvc.perform(in(tenant, post(feedbackPath(planId)), ownerJwt(tenant), decision(1, "APPROVE", null)))
                .andExpect(status().isCreated());
        awaitRunsOfKind(ticketId, "BUILD", 1L);

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), ownerJwt(tenant),
                        decision(1, "REQUEST_CHANGES", "Too late.")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_PLN_005"));

        assertEquals("APPROVED", plan(planId).get("state"));
        assertEquals(1L, runsOfKind(ticketId, "BUILD"));
    }

    /**
     * The agent's own agent token and machine token are both refused on the plan decision route, so an agent never
     * approves its own plan: the plan stays open and undecided and no BUILD run is queued.
     */
    @Test
    void decidePlan_agentsOwnCredentials_areRefusedAndLeaveThePlanUnchanged() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/").planId().toString();

        assertRefusedToAgentCredentials(agentToken, machineToken, () -> post(feedbackPath(planId)),
                decision(1, "APPROVE", null));

        assertStillProposed(planId);
        assertEquals(0L, runsOfKind(ticketId, "BUILD"));
    }

    /**
     * A member of the organization who is no admin is refused an approval with 403 GEN_SEC_003, and the plan stays open
     * and undecided.
     */
    @Test
    void decidePlan_memberWhoIsNoAdmin_answers403IncorrectRoleAndLeavesThePlanUnchanged() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        String planId = proposedPlan(ticketId, 1, "frontend/").planId().toString();

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), jwtOf(tenant.member().getUser()),
                        decision(1, "APPROVE", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"));

        assertStillProposed(planId);
    }

    // Two builds on the same files would leave the conflict to a person at review.
    /**
     * Another ticket of the agent has a queued build on a plan that covers backend/src/, and the owner approves a plan
     * that changes a file in that directory: the new BUILD run waits for the other ticket, the agent names the shared
     * file in a comment on the ticket, and a fire round leaves the run waiting. Once the other build is cancelled
     * without a pull request, the next fire round ends the wait.
     */
    @Test
    void decidePlan_anotherTicketBuildsOnTheSameFiles_buildWaitsUntilThatBuildEndsWithoutAPullRequest()
            throws Exception {
        // The other build is stored after this ticket's plan run ended, so its queued build never takes the
        // agent's slot before that plan run was fired.
        String ticketId = ticketWithEndedPlanRun();
        BuildRun other = queuedBuildRun(agentId);
        jdbcTemplate.update("UPDATE skills.agent_plan_versions SET file_scope = ?::text[] WHERE id = ?::uuid",
                "{" + SHARED_DIRECTORY + "}", other.planId());
        String planId = proposedPlan(ticketId, 1, "backend/src/main/App.java", "README.md").planId().toString();

        mockMvc.perform(in(tenant, post(feedbackPath(planId)), ownerJwt(tenant),
                        decision(1, "APPROVE", null)))
                .andExpect(status().isCreated());

        awaitRunsOfKind(ticketId, "BUILD", 1L);
        String waitingRunId = jdbcTemplate.queryForObject("SELECT id::text FROM skills.agent_runs "
                + "WHERE ticket_id = ?::uuid AND kind = 'BUILD' AND waiting_for_ticket_id = ?::uuid",
                String.class, ticketId, other.ticketId());
        assertEquals(1L, agentCommentsContaining(ticketId, agentId, "shared files backend/src/main/App.java"));

        agentRunSweepService.fireQueuedRuns();
        assertEquals(1L, count("SELECT count(*) FROM skills.agent_runs WHERE id = ?::uuid "
                + "AND waiting_for_ticket_id IS NOT NULL", waitingRunId), "the other ticket still builds");

        mockMvc.perform(in(tenant, post(ticketPath(other.ticketId()) + "/" + other.runId() + "/cancel"),
                        ownerJwt(tenant), null))
                .andExpect(status().isOk());
        agentRunSweepService.fireQueuedRuns();

        assertEquals(1L, count("SELECT count(*) FROM skills.agent_runs WHERE id = ?::uuid "
                + "AND waiting_for_ticket_id IS NULL", waitingRunId));
    }

    // ---------- start ----------

    /**
     * The owner starts a plan run for the assigned agent on a TODO ticket whose earlier plan run was cancelled: the
     * answer is 201 with a QUEUED PLAN run of that agent, and the ticket now has two PLAN runs.
     */
    @Test
    void startPlanRun_assignedAgentOnTodoTicketWithoutOpenRun_answers201AndQueuesAPlanRun() throws Exception {
        String ticketId = ticketWithEndedPlanRun();

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + agentId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("PLAN"))
                .andExpect(jsonPath("$.data.state").value("QUEUED"))
                .andExpect(jsonPath("$.data.agentUserId").value(agentId));

        assertEquals(2L, runsOfKind(ticketId, "PLAN"));
    }

    /**
     * Starting a plan run on a ticket whose first plan run is still open answers 409 SKL_AGW_016, and the ticket keeps
     * its one PLAN run.
     */
    @Test
    void startPlanRun_ticketHasAnOpenRun_answers409() throws Exception {
        String ticketId = createTicket(agentId);

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + agentId + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_016"));

        assertEquals(1L, runsOfKind(ticketId, "PLAN"));
    }

    // A ticket in work is not planned over; a person sends it back to TODO first.
    /**
     * Starting a plan run on a ticket moved to IN_PROGRESS answers 409 SKL_AGW_031: no PLAN run is added and the ticket
     * stays IN_PROGRESS.
     */
    @Test
    void startPlanRun_ticketNotInTodo_answers409AndQueuesNothing() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        assertEquals(200, updateTicketStatus(ticketId, "IN_PROGRESS").getResponse().getStatus());

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + agentId + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_031"));

        assertEquals(1L, runsOfKind(ticketId, "PLAN"));
        assertEquals("IN_PROGRESS", ticketStatus(ticketId));
    }

    /**
     * Starting a plan run for the tenant's member, a person and no agent assigned to the ticket, answers 422
     * SKL_AGW_011.
     */
    @Test
    void startPlanRun_userIsNotAnAssignedAgent_answers422() throws Exception {
        String ticketId = ticketWithEndedPlanRun();

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + personId() + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_011"));
    }

    /**
     * A ticket with three PLAN runs created in the last day, its cancelled first one and two more, is refused a fourth
     * with 429 GEN_API_004 that names the wait only in Retry-After, so a ticket that keeps being planned stops
     * spending sessions.
     */
    @Test
    void startPlanRun_ticketUsedItsPlanRunsOfTheDay_answers429() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        for (int i = 0; i < 2; i++) {
            jdbcTemplate.update("""
                    INSERT INTO skills.agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                         kind, state, finished_at)
                    VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, 'PLAN'::skills_agent_run_kind_enum,
                            'CANCELLED'::skills_agent_run_state_enum, now())
                    """, tenant.id(), ticketId, agentId, ownerUserId(tenant));
        }

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + agentId + "\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("GEN_API_004"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.error.errorValues").doesNotExist());
    }

    /**
     * The agent's own agent token and machine token are both refused on the start route, and no PLAN run is added to
     * the ticket.
     */
    @Test
    void startPlanRun_agentsOwnCredentials_areRefusedAndQueueNothing() throws Exception {
        String ticketId = ticketWithEndedPlanRun();

        assertRefusedToAgentCredentials(agentToken, machineToken, () -> post(ticketPath(ticketId) + "/start"),
                "{\"agentUserId\":\"" + agentId + "\"}");

        assertEquals(1L, runsOfKind(ticketId, "PLAN"));
    }

    // ---------- pull request ----------

    /**
     * An open pull request of an ended build run of the agent, as the build run's finish links it.
     */
    private PullRequestOfBuild openPullRequest() throws Exception {
        BuildRun build = queuedBuildRun(agentId);
        jdbcTemplate.update("UPDATE skills.agent_runs SET state = 'SUCCEEDED'::skills_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
        // A pull request number is unique per repository across every test class, so each test draws its own.
        int number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        String url = "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number;
        jdbcTemplate.update("""
                INSERT INTO skills.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                              repository_full_name, number, url, head_branch, head_sha)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/review', ?)
                """, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY, number, url,
                randomSha());
        return new PullRequestOfBuild(build, number);
    }

    private record PullRequestOfBuild(BuildRun build, int number) {
    }

    private static String randomSha() {
        byte[] bytes = new byte[20];
        ThreadLocalRandom.current().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    // ---------- agent work ----------

    private String agentWorkPath(String ticketId) {
        return ticketPath(ticketId);
    }

    /** Adds the user to the board with the given role, as the board's OWNER does. */
    private void addToBoard(String userId, String role) throws Exception {
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), ownerJwt(tenant),
                        "{\"userId\":\"" + userId + "\",\"role\":\"" + role + "\"}"))
                .andExpect(status().isCreated());
    }

    /**
     * The organization's owner reads a ticket with two plan versions and no pull request: the ended plan run,
     * both versions newest first with the newest one's review state and file scope, no pull request, and
     * the right to decide the plan.
     */
    @Test
    void getAgentWork_ownerOfAPlannedTicket_answersRunsAndPlansAndMayDecide() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        proposedPlan(ticketId, 1, "frontend/");
        String newestPlanId = proposedPlan(ticketId, 2, "frontend/", "README.md").agentPlanVersionId().toString();

        mockMvc.perform(in(tenant, get(agentWorkPath(ticketId)), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runs.length()").value(1))
                .andExpect(jsonPath("$.data.runs[0].kind").value("PLAN"))
                .andExpect(jsonPath("$.data.runs[0].state").value("CANCELLED"))
                .andExpect(jsonPath("$.data.plans.length()").value(2))
                .andExpect(jsonPath("$.data.plans[0].id").value(newestPlanId))
                .andExpect(jsonPath("$.data.plans[0].versionNumber").value(2))
                .andExpect(jsonPath("$.data.plans[0].reviewState").value("OPEN"))
                .andExpect(jsonPath("$.data.plans[0].fileScope[1]").value("README.md"))
                .andExpect(jsonPath("$.data.plans[0].ticketChanged").value(true))
                .andExpect(jsonPath("$.data.plans[1].versionNumber").value(1))
                .andExpect(jsonPath("$.data.plans[1].reviewState").doesNotExist())
                .andExpect(jsonPath("$.data.pullRequest").doesNotExist())
                .andExpect(jsonPath("$.data.callerCanDecide").value(true))
                .andExpect(jsonPath("$.data.ticketTitle").value(jdbcTemplate.queryForObject(
                        "SELECT title FROM kazan.tickets WHERE id = ?::uuid", String.class, ticketId)))
                .andExpect(jsonPath("$.data.ticketStatus").value(jdbcTemplate.queryForObject(
                        "SELECT status::text FROM kazan.tickets WHERE id = ?::uuid", String.class, ticketId)));
    }

    // A member who neither runs the organization nor owns one of the ticket's agents learns nothing about its work.
    /**
     * A member who is neither an organization admin nor the owner of the ticket's agent is refused the agent work with
     * 403 GEN_SEC_003.
     */
    @Test
    void getAgentWork_memberWhoIsNeitherAdminNorAgentOwner_isRefused() throws Exception {
        String ticketId = ticketWithEndedPlanRun();

        mockMvc.perform(in(tenant, get(agentWorkPath(ticketId)), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"));
    }

    // Deciding a plan is an organization right in Skills, so owning the agent lets a member read but not decide.
    /**
     * Once the agent is given to the tenant's member as its owner, that member reads the ticket's agent work with its
     * one plan, and the answer says the member may not decide the plan.
     */
    @Test
    void getAgentWork_memberWhoOwnsTheAgent_readsTheWorkButMayNotDecide() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        proposedPlan(ticketId, 1, "frontend/");
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ?::uuid WHERE id = ?::uuid",
                personId(), agentId);

        mockMvc.perform(in(tenant, get(agentWorkPath(ticketId)), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.plans.length()").value(1))
                .andExpect(jsonPath("$.data.callerCanDecide").value(false));
    }

    /**
     * The organization's admin, added to the board only as a VIEWER, reads the ticket's agent work and may decide its
     * plan, because deciding a plan is an organization right and not a board right.
     */
    @Test
    void getAgentWork_boardViewerWhoIsAnOrganizationAdmin_mayDecide() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        proposedPlan(ticketId, 1, "frontend/");
        addToBoard(tenant.admin().getUser().getId().toString(), "VIEWER");

        mockMvc.perform(in(tenant, get(agentWorkPath(ticketId)), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.callerCanDecide").value(true));
    }

    /**
     * A ticket whose build run opened a pull request shows that pull request from Skills' own record: its
     * number, its state on GitHub and the CI verdict on its head, which waits as PENDING until a workflow
     * run finishes. Nothing is read on GitHub for it.
     */
    @Test
    void getAgentWork_openPullRequest_showsItsNumberStateAndCiState() throws Exception {
        PullRequestOfBuild pullRequest = openPullRequest();

        mockMvc.perform(in(tenant, get(agentWorkPath(pullRequest.build().ticketId())), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pullRequest.number").value(pullRequest.number()))
                .andExpect(jsonPath("$.data.pullRequest.state").value("OPEN"))
                .andExpect(jsonPath("$.data.pullRequest.ciState").value("PENDING"))
                .andExpect(jsonPath("$.data.pullRequest.conflictHeadSha").doesNotExist());
    }

    // Skills' web API serves people, so the agent's session does not read the panel, not even on the board.
    /**
     * The agent, added to the board as a MEMBER, is refused the agent work with both its agent token and its machine
     * token.
     */
    @Test
    void getAgentWork_agentsOwnCredentialsOnTheBoard_areRefused() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        addToBoard(agentId, "MEMBER");

        assertRefusedToAgentCredentials(agentToken, machineToken, () -> get(agentWorkPath(ticketId)), null);
    }
}
