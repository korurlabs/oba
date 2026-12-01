package com.korur.oba.apps.kazan.agentrun.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunSweepService;
import com.korur.oba.apps.kazan.agentrun.support.AbstractAgentRunIT;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.shrine.agent.constant.AgentConstant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TicketAgentWorkControllerIT extends AbstractAgentRunIT {

    private static final String AGENT_ACTION_REFUSED = "AGT_SEC_002";
    private static final String SHARED_DIRECTORY = "backend/src/";
    private static final long DIFF_COMMENT_ID = 7_000_001L;
    private static final long ISSUE_COMMENT_ID = 7_000_002L;
    private static final String HELD_PATH = ".claude/settings.json";

    @Autowired
    private AgentRunSweepService agentRunSweepService;

    @Autowired
    private GithubClient githubClient;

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

    // A ticket in work is not planned over; a person sends it back to TODO first.
    @Test
    void startPlanRun_ticketNotInTodo_answers409AndQueuesNothing() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        assertEquals(200, updateTicket(ticketId, "{\"status\":\"IN_PROGRESS\"}").getResponse().getStatus());

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/agent-runs/start"), ownerJwt(tenant),
                        "{\"agentUserId\":\"" + agentId + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_040"));

        assertEquals(1L, runsOfKind(ticketId, "PLAN"));
        assertEquals("IN_PROGRESS", ticketStatus(ticketId));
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

    // ---------- send review ----------

    /**
     * An open pull request of the build run on a head GitHub reports too, whose files change no agent
     * configuration, with one diff comment and one conversation comment that count. The build run ended
     * unless it is to stay open.
     */
    private PullRequestUnderReview pullRequestUnderReview(boolean buildEnded) throws Exception {
        BuildRun build = queuedBuildRun(agentId);
        if (buildEnded) {
            jdbcTemplate.update("UPDATE kazan.ticket_agent_runs SET state = 'SUCCEEDED'::kazan_ticket_agent_run_state_enum, "
                    + "finished_at = now() WHERE id = ?::uuid", build.runId());
        }
        // A pull request number is unique per repository across every test class, so each test draws its own.
        int number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        String headSha = randomSha();
        String url = "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number;
        String pullRequestId = jdbcTemplate.queryForObject("""
                INSERT INTO kazan.ticket_agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                              repository_full_name, number, url, head_branch, head_sha)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/review', ?)
                RETURNING id::text
                """, String.class, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY,
                number, url, headSha);
        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, "agent-bot",
                Instant.parse("2026-11-30T08:00:00Z"), url, "claude/review", "main", headSha, APPROVAL_REPOSITORY, 1)))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
        // A sent FIX run reads the changed files before it fires.
        doReturn(new GithubPullRequestFileListPayload(List.of(
                new GithubPullRequestFilePayload("src/menu.ts", null, "modified", headSha)), true))
                .when(githubClient).listPullRequestFiles(APPROVAL_REPOSITORY, number);
        doReturn(List.of()).when(githubClient).listReviews(APPROVAL_REPOSITORY, number);
        stubDiffComment(number, "Rename this");
        doReturn(List.of(new GithubIssueCommentPayload(ISSUE_COMMENT_ID, "reviewer-two", "User", "And add a test",
                url + "#issuecomment-" + ISSUE_COMMENT_ID, Instant.parse("2026-11-30T09:10:00Z"))))
                .when(githubClient).listIssueComments(APPROVAL_REPOSITORY, number);
        return new PullRequestUnderReview(build, pullRequestId, number);
    }

    private void stubDiffComment(int number, String body) {
        doReturn(List.of(new GithubReviewCommentPayload(DIFF_COMMENT_ID, null, null, "reviewer-one", "User", body,
                "src/menu.ts", "c1", "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number + "#discussion_r"
                        + DIFF_COMMENT_ID, Instant.parse("2026-11-30T09:00:00Z"))))
                .when(githubClient).listReviewComments(APPROVAL_REPOSITORY, number);
    }

    private record PullRequestUnderReview(BuildRun build, String pullRequestId, int number) {
    }

    /** A send body naming each comment by its kind and ID, as the agent panel names it. */
    private static String sendBody(String... comments) {
        return "{\"comments\":[" + String.join(",", comments) + "]}";
    }

    private static String named(AgentReviewCommentKind kind, long id) {
        return "{\"kind\":\"" + kind.name() + "\",\"id\":" + id + "}";
    }

    private static String diffComment() {
        return named(AgentReviewCommentKind.REVIEW_COMMENT, DIFF_COMMENT_ID);
    }

    private static String issueComment() {
        return named(AgentReviewCommentKind.ISSUE_COMMENT, ISSUE_COMMENT_ID);
    }

    private static String randomSha() {
        byte[] bytes = new byte[20];
        ThreadLocalRandom.current().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private Map<String, Object> pullRequestRow(String pullRequestId) {
        return jdbcTemplate.queryForMap("SELECT fix_pending, pending_review_comments::text AS pending, "
                + "pending_sent_by_user_id::text AS sent_by, fix_runs_used FROM kazan.ticket_agent_pull_requests "
                + "WHERE id = ?::uuid", pullRequestId);
    }

    @Test
    void sendReview_noOpenRun_answers201AndServesTheCommentsAsTheyReadAtTheSend() throws Exception {
        PullRequestUnderReview review = pullRequestUnderReview(true);

        String runId = read(mockMvc.perform(in(tenant, post(ticketPath(review.build().ticketId())
                                + "/agent-runs/send-review"), ownerJwt(tenant),
                        sendBody(issueComment(), diffComment())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fixPending").value(false))
                .andExpect(jsonPath("$.data.commentCount").value(2))
                .andExpect(jsonPath("$.data.run.kind").value("FIX"))
                .andExpect(jsonPath("$.data.run.state").value("QUEUED"))
                .andExpect(jsonPath("$.data.run.agentUserId").value(agentId))
                .andReturn(), "$.data.run.id");

        Map<String, Object> stored = jdbcTemplate.queryForMap("SELECT sent_by_user_id::text AS sent_by, "
                + "plan_id::text AS plan_id FROM kazan.ticket_agent_runs WHERE id = ?::uuid", runId);
        assertEquals(ownerUserId(tenant), stored.get("sent_by"));
        assertEquals(review.build().planId(), stored.get("plan_id"));
        assertEquals(1, pullRequestRow(review.pullRequestId()).get("fix_runs_used"));
        // An edit on GitHub after the send does not change what the agent is asked to fix.
        stubDiffComment(review.number(), "Edited after the send");
        awaitFired(runId);
        mockMvc.perform(asAgent(token, post("/kazan/agent-runs/" + runId + "/start"),
                        "{\"sessionId\":\"session-review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewComments.length()").value(2))
                .andExpect(jsonPath("$.data.reviewComments[0].kind").value("REVIEW_COMMENT"))
                .andExpect(jsonPath("$.data.reviewComments[0].id").value(DIFF_COMMENT_ID))
                .andExpect(jsonPath("$.data.reviewComments[0].body").value("Rename this"))
                .andExpect(jsonPath("$.data.reviewComments[0].path").value("src/menu.ts"))
                .andExpect(jsonPath("$.data.reviewComments[1].kind").value("ISSUE_COMMENT"))
                .andExpect(jsonPath("$.data.reviewComments[1].id").value(ISSUE_COMMENT_ID));
    }

    @Test
    void sendReview_runOpen_answers202AndKeepsTheCommentsUntilTheRunEnds() throws Exception {
        PullRequestUnderReview review = pullRequestUnderReview(false);

        mockMvc.perform(in(tenant, post(ticketPath(review.build().ticketId()) + "/agent-runs/send-review"),
                        ownerJwt(tenant), sendBody(diffComment())))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.fixPending").value(true))
                .andExpect(jsonPath("$.data.commentCount").value(1))
                .andExpect(jsonPath("$.data.run").doesNotExist());

        Map<String, Object> pullRequest = pullRequestRow(review.pullRequestId());
        assertEquals(true, pullRequest.get("fix_pending"));
        assertEquals(ownerUserId(tenant), pullRequest.get("sent_by"));
        assertTrue(((String) pullRequest.get("pending")).contains("Rename this"));
        assertEquals(0, pullRequest.get("fix_runs_used"));
        assertEquals(0L, runsOfKind(review.build().ticketId(), "FIX"));
    }

    // The diff comment's ID named as a conversation comment names no counting comment.
    @Test
    void sendReview_idThatIsNotACountingCommentOfItsKind_answers422AndQueuesNothing() throws Exception {
        PullRequestUnderReview review = pullRequestUnderReview(true);

        mockMvc.perform(in(tenant, post(ticketPath(review.build().ticketId()) + "/agent-runs/send-review"),
                        ownerJwt(tenant), sendBody(diffComment(),
                                named(AgentReviewCommentKind.ISSUE_COMMENT, DIFF_COMMENT_ID))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_082"));

        assertEquals(0L, runsOfKind(review.build().ticketId(), "FIX"));
        assertEquals(false, pullRequestRow(review.pullRequestId()).get("fix_pending"));
    }

    @Test
    void sendReview_agentsOwnToken_answers403AgentActionRefusedAndQueuesNothing() throws Exception {
        PullRequestUnderReview review = pullRequestUnderReview(true);

        mockMvc.perform(asAgent(token, post(ticketPath(review.build().ticketId()) + "/agent-runs/send-review"),
                        sendBody(diffComment())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value(AgentConstant.ACTION_AGENT_RUN_CONTROL));

        assertEquals(0L, runsOfKind(review.build().ticketId(), "FIX"));
    }

    @Test
    void sendReview_ticketWithoutAPullRequest_answers404() throws Exception {
        String ticketId = ticketWithEndedPlanRun();

        mockMvc.perform(in(tenant, post(ticketPath(ticketId) + "/agent-runs/send-review"), ownerJwt(tenant),
                        sendBody(diffComment())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_030"));
    }

    // ---------- agent work ----------

    private String agentWorkPath(String ticketId) {
        return ticketPath(ticketId) + "/agent-work";
    }

    /** Adds the user to the board with the given role, as the board's OWNER does. */
    private void addToBoard(String userId, String role) throws Exception {
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), ownerJwt(tenant),
                        "{\"userId\":\"" + userId + "\",\"role\":\"" + role + "\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void getAgentWork_ownerOfAPlannedTicket_answersRunsAndPlansAndMayDecide() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        proposedPlan(ticketId, 1, "frontend/");
        String newestPlanId = proposedPlan(ticketId, 2, "frontend/", "README.md");

        mockMvc.perform(in(tenant, get(agentWorkPath(ticketId)), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runs.length()").value(1))
                .andExpect(jsonPath("$.data.runs[0].kind").value("PLAN"))
                .andExpect(jsonPath("$.data.runs[0].state").value("CANCELLED"))
                .andExpect(jsonPath("$.data.plans.length()").value(2))
                .andExpect(jsonPath("$.data.plans[0].id").value(newestPlanId))
                .andExpect(jsonPath("$.data.plans[0].versionNumber").value(2))
                .andExpect(jsonPath("$.data.plans[0].state").value("PROPOSED"))
                .andExpect(jsonPath("$.data.plans[0].fileScope[1]").value("README.md"))
                .andExpect(jsonPath("$.data.plans[0].ticketChanged").value(true))
                .andExpect(jsonPath("$.data.plans[1].versionNumber").value(1))
                .andExpect(jsonPath("$.data.pullRequest").doesNotExist())
                .andExpect(jsonPath("$.data.reviewComments.length()").value(0))
                .andExpect(jsonPath("$.data.reviewCommentsUnavailable").value(false))
                .andExpect(jsonPath("$.data.callerCanDecide").value(true));
    }

    // An organization member who is not on the board learns nothing about the board's agent work.
    @Test
    void getAgentWork_memberWhoIsNotOnTheBoard_answers404() throws Exception {
        String ticketId = ticketWithEndedPlanRun();

        mockMvc.perform(in(tenant, get(agentWorkPath(ticketId)), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_002"));
    }

    @Test
    void getAgentWork_boardViewer_readsTheWorkButMayNotDecide() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        proposedPlan(ticketId, 1, "frontend/");
        addToBoard(tenant.admin().getUser().getId().toString(), "VIEWER");

        mockMvc.perform(in(tenant, get(agentWorkPath(ticketId)), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.plans.length()").value(1))
                .andExpect(jsonPath("$.data.callerCanDecide").value(false));
    }

    @Test
    void getAgentWork_openPullRequest_listsTheCountingCommentsOldestFirst() throws Exception {
        PullRequestUnderReview review = pullRequestUnderReview(true);

        mockMvc.perform(in(tenant, get(agentWorkPath(review.build().ticketId())), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pullRequest.number").value(review.number()))
                .andExpect(jsonPath("$.data.pullRequest.state").value("OPEN"))
                .andExpect(jsonPath("$.data.reviewCommentsUnavailable").value(false))
                .andExpect(jsonPath("$.data.reviewComments.length()").value(2))
                .andExpect(jsonPath("$.data.reviewComments[0].kind").value("REVIEW_COMMENT"))
                .andExpect(jsonPath("$.data.reviewComments[0].id").value(DIFF_COMMENT_ID))
                .andExpect(jsonPath("$.data.reviewComments[0].path").value("src/menu.ts"))
                .andExpect(jsonPath("$.data.reviewComments[0].agentPossible").value(false))
                .andExpect(jsonPath("$.data.reviewComments[1].kind").value("ISSUE_COMMENT"))
                .andExpect(jsonPath("$.data.reviewComments[1].id").value(ISSUE_COMMENT_ID))
                .andExpect(jsonPath("$.data.reviewComments[1].authorLogin").value("reviewer-two"));
    }

    // A failed read shows no comments and says so, so a reader never takes part of the review for all of it.
    @Test
    void getAgentWork_githubCannotBeRead_answers200WithTheReviewFlaggedUnavailable() throws Exception {
        PullRequestUnderReview review = pullRequestUnderReview(true);
        doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE))
                .when(githubClient).listIssueComments(APPROVAL_REPOSITORY, review.number());

        mockMvc.perform(in(tenant, get(agentWorkPath(review.build().ticketId())), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pullRequest.number").value(review.number()))
                .andExpect(jsonPath("$.data.runs.length()").value(2))
                .andExpect(jsonPath("$.data.plans.length()").value(1))
                .andExpect(jsonPath("$.data.reviewComments.length()").value(0))
                .andExpect(jsonPath("$.data.reviewCommentsUnavailable").value(true));
    }

    @Test
    void getAgentWork_heldPullRequest_showsTheHeldRunHeadAndPaths() throws Exception {
        PullRequestUnderReview review = pullRequestUnderReview(true);
        String heldHeadSha = randomSha();
        jdbcTemplate.update("UPDATE kazan.ticket_agent_pull_requests SET held_run_kind = "
                + "'FIX'::kazan_ticket_agent_run_kind_enum, held_paths = ?::text[], held_head_sha = ?, "
                + "fix_pending = TRUE WHERE id = ?::uuid", "{" + HELD_PATH + "}", heldHeadSha, review.pullRequestId());

        mockMvc.perform(in(tenant, get(agentWorkPath(review.build().ticketId())), ownerJwt(tenant), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pullRequest.heldRunKind").value("FIX"))
                .andExpect(jsonPath("$.data.pullRequest.heldPaths.length()").value(1))
                .andExpect(jsonPath("$.data.pullRequest.heldPaths[0]").value(HELD_PATH))
                .andExpect(jsonPath("$.data.pullRequest.heldHeadSha").value(heldHeadSha))
                .andExpect(jsonPath("$.data.pullRequest.fixPending").value(true))
                .andExpect(jsonPath("$.data.pullRequest.fixRunsUsed").value(0))
                .andExpect(jsonPath("$.data.pullRequest.ciState").value("PENDING"));
    }

    // Reading starts no work, so the agent's own session on the board reads the panel too, never as a decider.
    @Test
    void getAgentWork_agentsOwnTokenOnTheBoard_answers200AndMayNotDecide() throws Exception {
        String ticketId = ticketWithEndedPlanRun();
        addToBoard(agentId, "MEMBER");

        mockMvc.perform(asAgent(token, get(agentWorkPath(ticketId)), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runs.length()").value(1))
                .andExpect(jsonPath("$.data.callerCanDecide").value(false));
    }
}
