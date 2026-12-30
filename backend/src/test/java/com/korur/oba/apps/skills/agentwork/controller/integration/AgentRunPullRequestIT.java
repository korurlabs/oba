package com.korur.oba.apps.skills.agentwork.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.awaitility.Awaitility;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubCommitListPayload;
import com.korur.oba.connect.github.dto.GithubCommitPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A BUILD run's finish links the pull request its session reports, over HTTP with the agent's machine
 * token, and that link is what keeps the agent's owner from approving the agent's own work: after the
 * finish, the owner's approval of the pull request is refused with 403 KAZ_SEC_012 and reason AGENT_OWNER,
 * and no approval is stored or posted. A pull request whose head branch lives in a fork is refused at the finish
 * with 403 SKL_AGW_002, nothing is linked and the run stays RUNNING. A linked pull request is shared in the
 * organization's pull requests channel in the agent's name, and its merge sets the ticket DONE and the share
 * MERGED.
 *
 * GitHub is played by the GitHub client spies, as in the approval tests: the tenant's organization stands
 * for the one that owns the GitHub integration, and the repository, the pull request, its commits and its
 * files are stubbed. No test reaches GitHub.
 */
class AgentRunPullRequestIT extends AbstractAgentRunIT {

    private static final String APPROVALS = "/kazan/pull-request-approvals";

    @Autowired
    private GithubClient githubClient;

    @Autowired
    private GithubApprovalsClient githubApprovalsClient;

    @Autowired
    private AgentPullRequestService agentPullRequestService;

    private String agentId;
    private String machineToken;
    private BuildRun build;
    private int number;
    private String headSha;
    private String url;

    @BeforeEach
    void setUpStartedBuildRun() throws Exception {
        agentId = fireableAgent();
        machineToken = issueMachineToken(agentId);
        build = queuedBuildRun(agentId);
        number = ThreadLocalRandom.current().nextInt(1, 999_999_999);
        headSha = randomSha();
        url = "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number;
        jdbcTemplate.update("UPDATE shrine.organization_members SET github_login = ? WHERE id = ?",
                "owner-" + uniqueSuffix(), tenant.owner().getId());

        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        doReturn(List.of(new GithubRepositoryPayload(ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE),
                APPROVAL_REPOSITORY, true))).when(githubClient).listRepositories();
        doReturn(new GithubCommitListPayload(List.of(new GithubCommitPayload(headSha, "agent-bot", "Build")), true))
                .when(githubClient).listPullRequestCommits(APPROVAL_REPOSITORY, number);
        doReturn(new GithubPullRequestFileListPayload(
                List.of(new GithubPullRequestFilePayload("src/main/java/App.java", null, "modified")), true))
                .when(githubClient).listPullRequestFiles(APPROVAL_REPOSITORY, number);
        doReturn(true).when(githubApprovalsClient).isConfigured();

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + build.runId() + "/start"),
                        "{\"sessionId\":\"session-build\"}"))
                .andExpect(status().isOk());
    }

    private static String randomSha() {
        byte[] bytes = new byte[20];
        ThreadLocalRandom.current().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /** Stubs the pull request as GitHub answers it, with its head branch in the given repository. */
    private void stubPullRequest(String headRepository) {
        String branch = "claude/" + jdbcTemplate.queryForObject("SELECT lower(key) FROM kazan.tickets WHERE id = ?::uuid",
                String.class, build.ticketId());
        doReturn(Optional.of(new GithubPullRequestPayload(number, "Build", GithubPullRequestState.OPEN, "agent-bot",
                "MEMBER", Instant.parse("2026-11-30T08:00:00Z"), url, branch, "main", headSha, headRepository,
                null, "main", null, null, null, List.of())))
                .when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
    }

    private long linkedPullRequests() {
        return count("SELECT count(*) FROM skills.agent_pull_requests WHERE agent_run_id = ?::uuid",
                build.runId());
    }

    /**
     * A BUILD run that finishes with its pull request's URL succeeds and links the OPEN pull request to its ticket, its
     * plan, the repository, the number and the head commit. The agent owner's approval of that pull request is then
     * refused with 403 KAZ_SEC_012 and reason AGENT_OWNER, and no approval is stored or posted to GitHub, so an owner
     * never approves their own agent's work.
     */
    @Test
    void finishRun_buildRunReportsItsPullRequest_linksItAndTheOwnersApprovalIsRefusedAsAgentOwner() throws Exception {
        stubPullRequest(APPROVAL_REPOSITORY);

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + build.runId() + "/finish"),
                        "{\"pullRequestUrl\":\"" + url + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("SUCCEEDED"));

        Map<String, Object> linked = jdbcTemplate.queryForMap("SELECT ticket_id::text AS ticket_id, "
                + "plan_id::text AS plan_id, repository_full_name, number, head_sha, state::text AS state "
                + "FROM skills.agent_pull_requests WHERE agent_run_id = ?::uuid", build.runId());
        assertEquals(build.ticketId(), linked.get("ticket_id"));
        assertEquals(build.planId(), linked.get("plan_id"));
        assertEquals(APPROVAL_REPOSITORY, linked.get("repository_full_name"));
        assertEquals(number, linked.get("number"));
        assertEquals(headSha, linked.get("head_sha"));
        assertEquals("OPEN", linked.get("state"));

        mockMvc.perform(in(tenant, post(APPROVALS), ownerJwt(tenant), "{\"repository\":\"" + APPROVAL_REPOSITORY
                        + "\",\"number\":" + number + ",\"headSha\":\"" + headSha + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("AGENT_OWNER"));

        assertEquals(0L, count("SELECT count(*) FROM kazan.pull_request_approvals WHERE repository_full_name = ? "
                + "AND pr_number = ?", APPROVAL_REPOSITORY, number));
        verify(githubApprovalsClient, never()).createApprovalCheckRun(anyString(), anyString(), anyString());
    }

    /** A public channel of the organization with the pull requests purpose, where pull requests are shared. */
    private void aPullRequestsChannel() throws Exception {
        mockMvc.perform(in(tenant, post("/kazan/chat/channels"), ownerJwt(tenant), "{\"name\":\"pull-requests"
                        + uniqueSuffix() + "\",\"visibility\":\"PUBLIC\",\"purpose\":\"PULL_REQUESTS\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    @Nested
    @DisplayName("Finishing a BUILD run with its pull request")
    class FinishRun {

        @Test
        @DisplayName("A linked pull request is shared in the organization's pull requests channel in the agent's "
                + "name, IN_REVIEW, with the ticket's key as its only note and no related ticket, though the agent "
                + "is no member of the ticket's board")
        void buildRunReportsItsPullRequest_sharesItInThePullRequestsChannelAsTheAgent() throws Exception {
            // Arrange
            // The organization has a pull requests channel, and GitHub knows the run's pull request.
            aPullRequestsChannel();
            stubPullRequest(APPROVAL_REPOSITORY);

            // Act: the agent finishes the run with its pull request's URL.
            mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + build.runId() + "/finish"),
                            "{\"pullRequestUrl\":\"" + url + "\"}"))
                    .andExpect(status().isOk());

            // Assert
            // The pull request is shared once, after the finish commits and on another thread.
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertEquals(1L, count(
                    "SELECT count(*) FROM kazan.pull_request_shares WHERE organization_id = ?::uuid AND number = ?",
                    tenant.id(), number)));
            // The share is the agent's, IN_REVIEW, notes the ticket's key and relates no ticket, since every
            // member who may open Kazan reads the channel.
            Map<String, Object> share = jdbcTemplate.queryForMap("SELECT s.author_id::text AS author_id, "
                    + "s.status::text AS status, s.note, (SELECT count(*) FROM kazan.pull_request_share_tickets t "
                    + "WHERE t.share_id = s.id) AS related_tickets FROM kazan.pull_request_shares s "
                    + "WHERE s.organization_id = ?::uuid AND s.number = ?", tenant.id(), number);
            assertEquals(agentId, share.get("author_id"));
            assertEquals("IN_REVIEW", share.get("status"));
            assertEquals(jdbcTemplate.queryForObject("SELECT key FROM kazan.tickets WHERE id = ?::uuid", String.class,
                    build.ticketId()), share.get("note"));
            assertEquals(0L, share.get("related_tickets"));
            // The share did not fail, so the agent wrote no failure comment on the ticket.
            assertEquals(0L, agentCommentsContaining(build.ticketId(), agentId, "could not be shared"));
        }
    }

    @Nested
    @DisplayName("Closing an agent's pull request that GitHub reports merged")
    class ClosePullRequest {

        @Test
        @DisplayName("A ticket that sits in the backlog when its agent's pull request merges is moved, alone, into "
                + "the board's ACTIVE sprint and set DONE there")
        void mergedWhileTheTicketSitsInTheBacklog_movesItDoneIntoTheActiveSprint() throws Exception {
            // Arrange
            // The agent's pull request is linked and shared for review.
            anAgentPullRequestSharedForReview();
            // A person put the ticket back in the backlog while the pull request waited, and the sprint has started.
            theTicketBackInTheBacklogWhileTheSprintStarted();

            // Act: GitHub reports the pull request merged into the default branch.
            agentPullRequestService.closePullRequest(tenant.organization().getId(), UUID.randomUUID().toString(),
                    APPROVAL_REPOSITORY, number, true, "main", "main");

            // Assert: the ticket is DONE in the ACTIVE sprint and left the backlog.
            Map<String, Object> ticket = jdbcTemplate.queryForMap("SELECT status::text AS status, sprint_id::text AS "
                    + "sprint_id, backlog_id FROM kazan.tickets WHERE id = ?::uuid", build.ticketId());
            assertEquals("DONE", ticket.get("status"));
            assertEquals(sprintId, ticket.get("sprint_id"));
            assertNull(ticket.get("backlog_id"));
        }

        @Test
        @DisplayName("The merge of an agent's pull request moves its share from IN_REVIEW to MERGED with its note "
                + "kept, after the merge commits and on another thread")
        void merged_marksTheShareMergedWithItsNoteKept() throws Exception {
            // Arrange
            // The agent's pull request is linked and shared for review.
            anAgentPullRequestSharedForReview();
            // A person put the ticket back in the backlog while the pull request waited, and the sprint has started.
            theTicketBackInTheBacklogWhileTheSprintStarted();

            // Act: GitHub reports the pull request merged into the default branch.
            agentPullRequestService.closePullRequest(tenant.organization().getId(), UUID.randomUUID().toString(),
                    APPROVAL_REPOSITORY, number, true, "main", "main");

            // Assert
            // The share turns MERGED.
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertEquals("MERGED",
                    shareStatus()));
            // Its note is still the ticket's key.
            assertEquals(jdbcTemplate.queryForObject("SELECT key FROM kazan.tickets WHERE id = ?::uuid", String.class,
                    build.ticketId()), jdbcTemplate.queryForObject("SELECT note FROM kazan.pull_request_shares "
                    + "WHERE organization_id = ?::uuid AND number = ?", String.class, tenant.id(), number));
        }

        /**
         * The organization has a pull requests channel, the BUILD run finished with its pull request, and the
         * share of that pull request is IN_REVIEW.
         */
        private void anAgentPullRequestSharedForReview() throws Exception {
            aPullRequestsChannel();
            stubPullRequest(APPROVAL_REPOSITORY);
            mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + build.runId() + "/finish"),
                            "{\"pullRequestUrl\":\"" + url + "\"}"))
                    .andExpect(status().isOk());
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertEquals("IN_REVIEW",
                    shareStatus()));
        }

        /** The ticket is back in the board's backlog in TODO, and the board's sprint is ACTIVE. */
        private void theTicketBackInTheBacklogWhileTheSprintStarted() {
            jdbcTemplate.update("UPDATE kazan.tickets SET sprint_id = NULL, status = 'TODO', backlog_id = "
                    + "(SELECT id FROM kazan.backlogs WHERE board_id = ?::uuid) WHERE id = ?::uuid", boardId,
                    build.ticketId());
            jdbcTemplate.update("UPDATE kazan.sprints SET status = 'ACTIVE'::kazan_sprint_status_enum, "
                    + "start_date = now() WHERE id = ?::uuid", sprintId);
        }

        /** The status of the pull request's share, or null while it has none. */
        private String shareStatus() {
            List<String> statuses = jdbcTemplate.queryForList("SELECT status::text FROM kazan.pull_request_shares "
                    + "WHERE organization_id = ?::uuid AND number = ?", String.class, tenant.id(), number);
            // No share yet while the share listener still runs.
            if (statuses.isEmpty()) {
                return null;
            }
            return statuses.getFirst();
        }
    }

    /**
     * A finish that reports a pull request whose head branch is in a fork is refused with 403 SKL_AGW_002, links
     * nothing and leaves the run RUNNING, since anyone who can read the repository can open a pull request from a
     * fork's branch with the run's name.
     */
    @Test
    void finishRun_pullRequestFromAFork_answers403AndLinksNothingAndKeepsTheRunRunning() throws Exception {
        stubPullRequest("someone-else/" + APPROVAL_REPOSITORY.substring(APPROVAL_REPOSITORY.indexOf('/') + 1));

        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + build.runId() + "/finish"),
                        "{\"pullRequestUrl\":\"" + url + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SKL_AGW_002"));

        assertEquals(0L, linkedPullRequests());
        assertEquals("RUNNING", run(build.runId()).get("state"));
    }
}
