package com.korur.oba.apps.kazan.agentrun.controller.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

// 3. Java SDK
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.service.AgentPullRequestService;
import com.korur.oba.apps.kazan.agentrun.support.AbstractAgentRunIT;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.shrine.agent.constant.AgentConstant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A person's retry and cancel of an agent's run on a ticket, over HTTP. A run spends its owner's session
 * usage and acts on the repository, so only a person controls it: an agent's token is refused with 403
 * AGT_SEC_002, even on its own run, and nothing is queued or ended for it.
 *
 * A retry queues the kind that failed again: a BUILD on the plan a person approved. When the ticket's open
 * pull request holds a FIX or CI_FIX run because it changes agent configuration, a person's retry releases
 * that run and queues the held kind; an agent's retry leaves the hold in place. A cancel ends the open run
 * as CANCELLED and keeps the ticket's status; a run that has ended keeps its end.
 *
 * Sessions start and end their runs over HTTP with the agent's token, so each test walks the run the way a
 * session and a person do.
 */
class TicketAgentRunControllerIT extends AbstractAgentRunIT {

    private static final String AGENT_ACTION_REFUSED = "AGT_SEC_002";
    private static final String AGENT_CONFIG_PATH = ".claude/settings.json";

    @Autowired
    private GithubClient githubClient;

    @Autowired
    private AgentPullRequestService agentPullRequestService;

    private String agentId;
    private String token;

    @BeforeEach
    void setUpAgent() throws Exception {
        agentId = fireableAgent();
        token = issueToken(tenant, agentId);
    }

    private String runsOf(String ticketId) {
        return "/kazan/boards/" + boardId + "/tickets/" + ticketId + "/agent-runs";
    }

    private void startAsAgent(String runId) throws Exception {
        mockMvc.perform(asAgent(token, post("/kazan/agent-runs/" + runId + "/start"), "{\"sessionId\":\"session\"}"))
                .andExpect(status().isOk());
    }

    private void failAsAgent(String runId) throws Exception {
        mockMvc.perform(asAgent(token, post("/kazan/agent-runs/" + runId + "/fail"),
                        "{\"reason\":\"VERIFICATION_FAILED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("FAILED"));
    }

    private long runCount(String ticketId) {
        return count("SELECT count(*) FROM kazan.ticket_agent_runs WHERE ticket_id = ?::uuid", ticketId);
    }

    @Test
    void retryRun_agentsOwnToken_answers403AgentActionRefusedAndQueuesNothing() throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);

        mockMvc.perform(asAgent(token, post(runsOf(ticketId) + "/retry"), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value(AgentConstant.ACTION_AGENT_RUN_CONTROL));

        assertEquals(1L, runCount(ticketId));
    }

    @Test
    void cancelRun_agentsOwnToken_answers403AgentActionRefusedAndKeepsTheRunOpen() throws Exception {
        String ticketId = createTicket(agentId);
        String runId = runIdOf(ticketId, agentId);
        awaitFired(runId);

        mockMvc.perform(asAgent(token, post(runsOf(ticketId) + "/" + runId + "/cancel"), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value(AgentConstant.ACTION_AGENT_RUN_CONTROL));

        assertEquals("QUEUED", run(runId).get("state"));
    }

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
                + "plan_id::text AS plan_id, agent_owner_user_id::text AS owner FROM kazan.ticket_agent_runs "
                + "WHERE id = ?::uuid", retriedRunId);
        assertEquals(Map.of("kind", "BUILD", "state", "QUEUED", "plan_id", build.planId(), "owner",
                ownerUserId(tenant)), retried);
        assertEquals("FAILED", run(build.runId()).get("state"), "the failed run keeps its end");
        awaitFired(retriedRunId);
    }

    @Test
    void retryRun_pullRequestHoldsACiFixRun_releasesTheHoldAndQueuesTheCiFixRun() throws Exception {
        BuildRun build = queuedBuildRun(agentId);
        int number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        String headSha = randomSha();
        String pullRequestId = heldCiFixPullRequest(build, number, headSha);
        stubHeadOnGithub(number, headSha, 1);

        mockMvc.perform(asAgent(token, post(runsOf(build.ticketId()) + "/retry"), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED));
        assertEquals("CI_FIX", heldRunKind(pullRequestId), "an agent's retry leaves the hold in place");

        String releasedRunId = read(mockMvc.perform(in(tenant, post(runsOf(build.ticketId()) + "/retry"),
                        ownerJwt(tenant), null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("CI_FIX"))
                .andExpect(jsonPath("$.data.state").value("QUEUED"))
                .andExpect(jsonPath("$.data.planId").value(build.planId()))
                .andExpect(jsonPath("$.data.agentUserId").value(agentId))
                .andReturn(), "$.data.id");

        Map<String, Object> pullRequest = jdbcTemplate.queryForMap("SELECT held_run_kind::text AS held_run_kind, "
                + "held_paths, ci_rounds_used FROM kazan.ticket_agent_pull_requests WHERE id = ?::uuid", pullRequestId);
        assertNull(pullRequest.get("held_run_kind"));
        assertNull(pullRequest.get("held_paths"));
        assertEquals(1, pullRequest.get("ci_rounds_used"), "a released CI fix run uses a CI round");
        assertEquals(3L, runCount(build.ticketId()), "the plan and build runs and the released run");
        assertEquals("SUCCEEDED", run(build.runId()).get("state"), "the build keeps its end");
        // The head on GitHub is the one the person released, so the run fires and its brief serves that head.
        awaitFired(releasedRunId);
        mockMvc.perform(asAgent(token, post("/kazan/agent-runs/" + releasedRunId + "/start"),
                        "{\"sessionId\":\"session-ci-fix\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pullRequest.number").value(number))
                .andExpect(jsonPath("$.data.pullRequest.headSha").value(headSha));
    }

    /**
     * A push after the release adds agent configuration. The check before the fire reads the new head, holds
     * the run on it instead of firing it, and gives the CI round back.
     */
    @Test
    void retryRun_headMovesToAgentConfigurationBeforeTheFire_holdsTheRunAndFiresNothing() throws Exception {
        BuildRun build = queuedBuildRun(agentId);
        int number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        String releasedHead = randomSha();
        String pushedHead = randomSha();
        String pullRequestId = heldCiFixPullRequest(build, number, releasedHead);
        stubHeadOnGithub(number, pushedHead, 2);
        doReturn(new GithubPullRequestFileListPayload(List.of(
                new GithubPullRequestFilePayload("src/main/java/App.java", null, "modified", pushedHead),
                new GithubPullRequestFilePayload(AGENT_CONFIG_PATH, null, "added", pushedHead)), true))
                .when(githubClient).listPullRequestFiles(APPROVAL_REPOSITORY, number);

        String releasedRunId = read(mockMvc.perform(in(tenant, post(runsOf(build.ticketId()) + "/retry"),
                        ownerJwt(tenant), null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.state").value("QUEUED"))
                .andReturn(), "$.data.id");
        awaitFireRoundsDone();

        Map<String, Object> run = run(releasedRunId);
        assertEquals("CANCELLED", run.get("state"));
        assertEquals("HELD_BEFORE_FIRE", run.get("failure_reason"));
        assertNull(run.get("fired_at"), "the routine was never fired for the run");
        Map<String, Object> pullRequest = jdbcTemplate.queryForMap("SELECT held_run_kind::text AS held_run_kind, "
                + "held_head_sha, array_to_string(held_paths, ',') AS held_paths, ci_rounds_used "
                + "FROM kazan.ticket_agent_pull_requests WHERE id = ?::uuid", pullRequestId);
        assertEquals("CI_FIX", pullRequest.get("held_run_kind"));
        assertEquals(pushedHead, pullRequest.get("held_head_sha"));
        assertEquals(AGENT_CONFIG_PATH, pullRequest.get("held_paths"));
        assertEquals(0, pullRequest.get("ci_rounds_used"), "a run that never ran gives its CI round back");
    }

    /**
     * The check before the fire read the pull request before GitHub, and a push webhook moves the head while
     * the files are read. The hold must start from the row the lock finds: the pushed head and its pending CI
     * stay recorded, not the head and the red CI read before GitHub was called.
     */
    @Test
    void retryRun_headPushedWhileTheFilesAreReadBeforeTheFire_holdKeepsThePushedHeadAndItsPendingCi()
            throws Exception {
        BuildRun build = queuedBuildRun(agentId);
        int number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        String releasedHead = randomSha();
        String pushedHead = randomSha();
        String pullRequestId = heldCiFixPullRequest(build, number, releasedHead);
        stubHeadOnGithub(number, pushedHead, 1);
        GithubPullRequestFileListPayload files = new GithubPullRequestFileListPayload(List.of(
                new GithubPullRequestFilePayload(AGENT_CONFIG_PATH, null, "added", pushedHead)), true);
        doAnswer((InvocationOnMock invocation) -> {
            agentPullRequestService.applyPush(UUID.fromString(tenant.id()), UUID.randomUUID().toString(),
                    APPROVAL_REPOSITORY, number, pushedHead);
            return files;
        }).when(githubClient).listPullRequestFiles(APPROVAL_REPOSITORY, number);

        String releasedRunId = read(mockMvc.perform(in(tenant, post(runsOf(build.ticketId()) + "/retry"),
                        ownerJwt(tenant), null))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.id");
        awaitFireRoundsDone();

        assertEquals("CANCELLED", run(releasedRunId).get("state"));
        Map<String, Object> pullRequest = jdbcTemplate.queryForMap("SELECT head_sha, ci_state::text AS ci_state, "
                + "held_run_kind::text AS held_run_kind, held_head_sha, state::text AS state "
                + "FROM kazan.ticket_agent_pull_requests WHERE id = ?::uuid", pullRequestId);
        assertEquals(pushedHead, pullRequest.get("head_sha"), "the push recorded during the read is kept");
        assertEquals("PENDING", pullRequest.get("ci_state"), "the pushed head waits for its own CI");
        assertEquals("OPEN", pullRequest.get("state"));
        assertEquals("CI_FIX", pullRequest.get("held_run_kind"));
        assertEquals(pushedHead, pullRequest.get("held_head_sha"));
    }

    /**
     * The pull request merged after a CI fix run failed on it, and a person retries that run. A merge cancels
     * no run, so the retried run waits QUEUED with no open pull request: the fire ends it instead of firing it
     * on a head nobody checked, and reads nothing on GitHub.
     */
    @Test
    void retryRun_pullRequestMergedBeforeTheFire_endsTheCiFixRunAndFiresNothing() throws Exception {
        BuildRun build = queuedBuildRun(agentId);
        int number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        String pullRequestId = heldCiFixPullRequest(build, number, randomSha());
        jdbcTemplate.update("""
                INSERT INTO kazan.ticket_agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     plan_id, kind, state, finished_at, failure_reason)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?::uuid, 'CI_FIX'::kazan_ticket_agent_run_kind_enum,
                        'FAILED'::kazan_ticket_agent_run_state_enum, now(), 'VERIFICATION_FAILED')
                """, tenant.id(), build.ticketId(), agentId, ownerUserId(tenant), build.planId());
        jdbcTemplate.update("UPDATE kazan.ticket_agent_pull_requests SET state = "
                + "'MERGED'::kazan_ticket_agent_pull_request_state_enum, held_run_kind = NULL, held_paths = NULL, "
                + "held_head_sha = NULL WHERE id = ?::uuid", pullRequestId);

        String retriedRunId = read(mockMvc.perform(in(tenant, post(runsOf(build.ticketId()) + "/retry"),
                        ownerJwt(tenant), null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("CI_FIX"))
                .andExpect(jsonPath("$.data.state").value("QUEUED"))
                .andReturn(), "$.data.id");
        awaitFireRoundsDone();

        Map<String, Object> run = run(retriedRunId);
        assertEquals("CANCELLED", run.get("state"));
        assertEquals("PULL_REQUEST_ENDED", run.get("failure_reason"));
        assertNull(run.get("fired_at"), "the routine was never fired for the run");
        verify(githubClient, never()).getPullRequest(APPROVAL_REPOSITORY, number);
        verify(githubClient, never()).listPullRequestFiles(APPROVAL_REPOSITORY, number);
        assertEquals("MERGED", jdbcTemplate.queryForObject("SELECT state::text FROM "
                + "kazan.ticket_agent_pull_requests WHERE id = ?::uuid", String.class, pullRequestId));
        assertNull(heldRunKind(pullRequestId), "an ended pull request holds no run");
    }

    /**
     * Ends the build run and links a pull request whose CI_FIX run is held on the given head, the head the
     * person reads when they release it.
     */
    private String heldCiFixPullRequest(BuildRun build, int number, String headSha) {
        jdbcTemplate.update("UPDATE kazan.ticket_agent_runs SET state = 'SUCCEEDED'::kazan_ticket_agent_run_state_enum, "
                + "finished_at = now() WHERE id = ?::uuid", build.runId());
        // A pull request number is unique per repository across every test class, so each test draws its own.
        return jdbcTemplate.queryForObject("""
                INSERT INTO kazan.ticket_agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                              repository_full_name, number, url, head_branch,
                                                              head_sha, ci_state, held_run_kind, held_paths,
                                                              held_head_sha)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?, ?, ?, 'claude/held', ?,
                        'RED'::kazan_ticket_agent_pull_request_ci_state_enum,
                        'CI_FIX'::kazan_ticket_agent_run_kind_enum, ARRAY['.claude/settings.json'], ?)
                RETURNING id::text
                """, String.class, tenant.id(), build.ticketId(), build.planId(), build.runId(), APPROVAL_REPOSITORY,
                number, "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number, headSha, headSha);
    }

    /** Stubs the pull request as GitHub answers it, on the given head and counting the given changed files. */
    private void stubHeadOnGithub(int number, String headSha, int changedFiles) {
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, "agent-bot",
                Instant.parse("2026-11-30T08:00:00Z"), "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number,
                "claude/held", "main", headSha, APPROVAL_REPOSITORY, changedFiles)))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
    }

    private static String randomSha() {
        byte[] bytes = new byte[20];
        ThreadLocalRandom.current().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private String heldRunKind(String pullRequestId) {
        return jdbcTemplate.queryForObject("SELECT held_run_kind::text FROM kazan.ticket_agent_pull_requests "
                + "WHERE id = ?::uuid", String.class, pullRequestId);
    }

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
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_024"));

        assertEquals(ended, run(runId));
        assertEquals("FAILED", ended.get("state"));
    }
}
