package com.korur.oba.apps.kaya.agentwork.listener.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.support.AgentPlanFixture;
import com.korur.oba.apps.kaya.agentwork.support.AgentTicketFixture;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GitHub deliveries of pull request pushes end to end, signed as GitHub signs them, through the
 * webhook controller and the listener of agent runs to the database: a push on top of the recorded
 * head of a pull request an agent run opened moves the head and counts, and a pull request no run
 * opened gets nothing. A delivery that does not start from the recorded head, as an opened delivery,
 * a late one or one sent again, records nothing and never moves the head back.
 *
 * The pull requests have no push allowance, as when a person pushes to the agent's branch, so every
 * move is noticed as unchecked and the first one is commented on the ticket. The ticket sits in no
 * backlog of its own, as a ticket in a sprint does, on a board that has its backlog, as every board does.
 *
 * GitHub is played by the GitHub client spies: the integration is enabled for the App's organization, and
 * every pushed head, compared with the base branch, changes one application file and no agent
 * configuration. No test reaches GitHub.
 */
class AgentRunGithubWebhookIT extends ObaIntegrationTest {

    private static final String WEBHOOK = "/kazan/integrations/github";
    private static final int NUMBER = 17;
    private static final String FIRST_SHA = "1111111111111111111111111111111111111111";
    private static final String SECOND_SHA = "2222222222222222222222222222222222222222";
    private static final String THIRD_SHA = "3333333333333333333333333333333333333333";

    private final List<String> repositories = new ArrayList<>();
    private final List<UUID> boardIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    @Autowired
    private GithubClient githubClient;

    @Autowired
    private GithubApprovalsClient githubApprovalsClient;

    /**
     * A push moves the head only for the organization the integration is set up for, and only after the files
     * of the pushed head were read against the base branch "main" the deliveries name.
     */
    @BeforeEach
    void stubGithub() {
        doReturn(true).when(githubClient).isEnabledFor(GITHUB_WEBHOOK_ORGANIZATION_ID);
        doReturn(Optional.of(new GithubComparisonPayload("ahead",
                List.of(new GithubPullRequestFilePayload("src/main/java/App.java", null, "modified")), true)))
                .when(githubApprovalsClient).compareCommits(anyString(), eq("main"), anyString());
    }

    @AfterEach
    void cleanUp() {
        for (String repository : repositories) {
            jdbcTemplate.update("DELETE FROM kazan.pull_request_pushers WHERE repository_full_name = ?", repository);
        }
        for (UUID boardId : boardIds) {
            String tickets = "SELECT id FROM kazan.tickets WHERE board_id = ?";
            jdbcTemplate.update("DELETE FROM kaya.agent_pull_requests WHERE ticket_id IN (" + tickets + ")",
                    boardId);
            jdbcTemplate.update("DELETE FROM kaya.plans WHERE ticket_id IN (" + tickets + ")", boardId);
            jdbcTemplate.update("DELETE FROM kaya.agent_runs WHERE ticket_id IN (" + tickets + ")", boardId);
            jdbcTemplate.update("DELETE FROM kazan.tickets WHERE board_id = ?", boardId);
            jdbcTemplate.update("DELETE FROM kazan.boards WHERE id = ?", boardId);
        }
        for (UUID userId : userIds) {
            jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", userId);
        }
    }

    /**
     * A signed opened delivery for a pull request that an agent build run opened names no head before it, so it
     * leaves the head linked when the run finished, counts no push and stores no delivery; the sweep reads the head
     * from GitHub.
     */
    @Test
    void openedDelivery_linkedPullRequest_leavesTheHeadToTheSweep() throws Exception {
        // Arrange
        String repository = repository();
        UUID pullRequestId = openedByAgentRun(repository);
        String deliveryId = UUID.randomUUID().toString();

        // Act
        deliver(deliveryId, pullRequest("opened", repository, null, SECOND_SHA));

        // Assert
        assertThat(headOf(pullRequestId)).isEqualTo(FIRST_SHA);
        assertThat(pushesOf(pullRequestId)).isZero();
        assertThat(deliveriesOf(pullRequestId)).isZero();
    }

    /**
     * Two signed synchronize deliveries in the order of their pushes, each on top of the head before it, move the head
     * to the second push, count two pushes and store two deliveries.
     */
    @Test
    void synchronizeDeliveries_inOrder_moveTheHeadAndCountEachPush() throws Exception {
        // Arrange
        String repository = repository();
        UUID pullRequestId = openedByAgentRun(repository);

        // Act
        deliver(UUID.randomUUID().toString(), pullRequest("synchronize", repository, FIRST_SHA, SECOND_SHA));
        deliver(UUID.randomUUID().toString(), pullRequest("synchronize", repository, SECOND_SHA, THIRD_SHA));

        // Assert
        assertThat(headOf(pullRequestId)).isEqualTo(THIRD_SHA);
        assertThat(pushesOf(pullRequestId)).isEqualTo(2);
        assertThat(deliveriesOf(pullRequestId)).isEqualTo(2);
    }

    /**
     * A signed synchronize delivery with no push allowance before it, for a pull request whose ticket sits in no
     * backlog of its own, is accepted and applies in full: the head moves and counts, the pushed head is recorded
     * as unchecked, and the agent writes exactly one comment on the ticket that names the pull request and head.
     * A ticket without a backlog of its own is a valid ticket, and the comment never needs that backlog.
     */
    @Test
    void synchronizeDelivery_withoutAllowance_onTicketWithoutItsOwnBacklog_recordsTheHeadAndComments()
            throws Exception {
        // Arrange: the fixture's ticket is in no backlog, and the pull request has no push allowance.
        String repository = repository();
        UUID pullRequestId = openedByAgentRun(repository);
        assertThat(count("""
                SELECT count(*) FROM kazan.tickets t JOIN kaya.agent_pull_requests p ON p.ticket_id = t.id
                WHERE p.id = ? AND t.backlog_id IS NULL
                """, pullRequestId)).isOne();

        // Act: deliver answers 200 only when the whole move, the comment included, committed.
        deliver(UUID.randomUUID().toString(), pullRequest("synchronize", repository, FIRST_SHA, SECOND_SHA));

        // Assert: the head, the count and the unchecked-push record hold, and the agent commented once.
        assertThat(headOf(pullRequestId)).isEqualTo(SECOND_SHA);
        assertThat(pushesOf(pullRequestId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT unchecked_push_head_sha FROM kaya.agent_pull_requests WHERE id = ?", String.class,
                pullRequestId)).isEqualTo(SECOND_SHA);
        assertThat(count("""
                SELECT count(*) FROM kazan.comments c
                JOIN kaya.agent_pull_requests p ON p.ticket_id = c.ticket_id
                JOIN kaya.agent_runs r ON r.id = p.agent_run_id
                WHERE p.id = ? AND c.author_id = r.agent_user_id AND c.content = ?
                """, pullRequestId, String.format(AgentPullRequestConstant.COMMENT_UNCHECKED_PUSH, NUMBER,
                SECOND_SHA))).isOne();
    }

    /**
     * A signed opened delivery for a pull request no agent run opened is accepted, and no agent pull request is stored
     * for its repository.
     */
    @Test
    void openedDelivery_unlinkedPullRequest_recordsNoAgentPullRequest() throws Exception {
        // Arrange
        String repository = repository();
        String deliveryId = UUID.randomUUID().toString();

        // Act
        deliver(deliveryId, pullRequest("opened", repository, null, FIRST_SHA));

        // Assert
        assertThat(count("SELECT count(*) FROM kaya.agent_pull_requests WHERE repository_full_name = ?",
                repository)).isZero();
    }

    /**
     * After two pushes were applied in order, the first push arrives again: once as a redelivery with its own delivery
     * id and once replayed under a fresh one. Both name a head before the push that is no longer the recorded one, so
     * the head stays on the second push, the count at two and the stored deliveries at two.
     */
    @Test
    void lateAndReplayedDeliveries_ofAnOlderPush_keepTheNewerHeadAndTheCount() throws Exception {
        // Arrange
        String repository = repository();
        UUID pullRequestId = openedByAgentRun(repository);
        String firstPush = UUID.randomUUID().toString();
        deliver(firstPush, pullRequest("synchronize", repository, FIRST_SHA, SECOND_SHA));
        deliver(UUID.randomUUID().toString(), pullRequest("synchronize", repository, SECOND_SHA, THIRD_SHA));

        // Act
        deliver(firstPush, pullRequest("synchronize", repository, FIRST_SHA, SECOND_SHA));
        deliver(UUID.randomUUID().toString(), pullRequest("synchronize", repository, FIRST_SHA, SECOND_SHA));

        // Assert
        assertThat(headOf(pullRequestId)).isEqualTo(THIRD_SHA);
        assertThat(pushesOf(pullRequestId)).isEqualTo(2);
        assertThat(deliveriesOf(pullRequestId)).isEqualTo(2);
    }

    /**
     * A signed synchronize delivery whose pushed head cannot be read on GitHub, as when the approvals App may
     * not read the repository's contents, is still answered 200. The head does not move and the push does not
     * count, but the pushed head is stored as not checked, which refuses the agent's pushes until a sweep
     * reads it. The record is committed, and the pusher listener that handles the same delivery still records
     * who pushed.
     */
    @Test
    void synchronizeDelivery_headCannotBeRead_isAnsweredOkAndRecordsTheHeadAsNotChecked() throws Exception {
        // Arrange: GitHub refuses the read of the pushed head's files.
        String repository = repository();
        UUID pullRequestId = openedByAgentRun(repository);
        doThrow(new IllegalStateException("Resource not accessible by integration"))
                .when(githubApprovalsClient).compareCommits(repository, "main", SECOND_SHA);

        // Act: deliver expects the 200 that tells GitHub the delivery was handled.
        deliver(UUID.randomUUID().toString(), pullRequest("synchronize", repository, FIRST_SHA, SECOND_SHA));

        // Assert: no move, no count, no stored delivery, and the pushed head on record as not checked.
        assertThat(headOf(pullRequestId)).isEqualTo(FIRST_SHA);
        assertThat(pushesOf(pullRequestId)).isZero();
        assertThat(deliveriesOf(pullRequestId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT not_checked_head_sha FROM kaya.agent_pull_requests WHERE id = ?", String.class,
                pullRequestId)).isEqualTo(SECOND_SHA);
        // The other listener of the delivery ran too: the sender is recorded as the pusher of the head.
        assertThat(count("SELECT count(*) FROM kazan.pull_request_pushers WHERE repository_full_name = ? "
                + "AND head_sha = ?", repository, SECOND_SHA)).isOne();
    }

    /**
     * Both listeners of a pull request delivery are wired as in production, Kaya's first and the one that
     * records who pushed after it. A signed synchronize delivery moves the head, and posting the failing push
     * check on that head then fails on GitHub. Kaya logs the failure and does not throw, so the webhook answers
     * 200 and the second listener still records the sender as the pusher of the head, which is what keeps that
     * person from approving the change they pushed. The move had committed with its records, so the head is
     * not recorded as not checked.
     */
    @Test
    void synchronizeDelivery_checkRunPostFailsAfterTheMove_isAnsweredOkAndRecordsThePusher() throws Exception {
        // Arrange: the approvals App is set up, and GitHub fails the push check on the pushed head. The pull
        // request has no push allowance, so its move calls for that check.
        String repository = repository();
        UUID pullRequestId = openedByAgentRun(repository);
        doReturn(true).when(githubApprovalsClient).isConfigured();
        doThrow(new GithubOutcomeUnknownException()).when(githubApprovalsClient)
                .createPushCheckRun(eq(repository), eq(SECOND_SHA), anyString());

        // Act: deliver expects the 200 that tells GitHub the delivery was handled.
        deliver(UUID.randomUUID().toString(), pullRequest("synchronize", repository, FIRST_SHA, SECOND_SHA));

        // Assert: the move committed before the post failed: the head moved, the push counted and is on record
        // as pushed without an allowance, and the head is not on record as not checked, since it was checked.
        assertThat(headOf(pullRequestId)).isEqualTo(SECOND_SHA);
        assertThat(pushesOf(pullRequestId)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT unchecked_push_head_sha FROM kaya.agent_pull_requests WHERE id = ?", String.class,
                pullRequestId)).isEqualTo(SECOND_SHA);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT not_checked_head_sha FROM kaya.agent_pull_requests WHERE id = ?", String.class,
                pullRequestId)).isNull();
        // The listener after Kaya's ran: the sender is recorded as the pusher of the head.
        assertThat(count("SELECT count(*) FROM kazan.pull_request_pushers WHERE repository_full_name = ? "
                + "AND head_sha = ?", repository, SECOND_SHA)).isOne();
    }

    // ── Deliveries ──────────────────────────────────────────────────────────

    /** Sends the body signed with the webhook secret, as GitHub does, and expects it accepted. */
    private void deliver(String deliveryId, String body) throws Exception {
        byte[] bytes = GithubWebhookMocks.bytes(body);
        MockHttpServletRequestBuilder request = post(WEBHOOK)
                .header("X-GitHub-Event", "pull_request")
                .header("X-GitHub-Delivery", deliveryId)
                .header("User-Agent", "GitHub-Hookshot/0a1b2c3")
                .header("X-Hub-Signature-256", GithubWebhookMocks.sign(GITHUB_WEBHOOK_SECRET, bytes))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bytes);
        mockMvc.perform(request).andExpect(status().isOk());
    }

    /**
     * A pull_request delivery of the App's installation, sent by ada-dev, for pull request NUMBER. GitHub names the
     * head before the push in "before" on synchronize only, so a null before leaves the field out.
     */
    private static String pullRequest(String action, String repository, String before, String headSha) {
        String beforeField = before == null ? "" : "\"before\":\"" + before + "\",\"after\":\"" + headSha + "\",";
        return """
                {"action":"%s","number":%d,%s"installation":{"id":%s,"node_id":"MDIz"},
                 "repository":{"id":42,"full_name":"%s","private":true,"default_branch":"main"},
                 "sender":{"login":"ada-dev","type":"User","id":7},
                 "pull_request":{"number":%d,"title":"Fix the menu","state":"open","draft":false,
                  "merged_at":null,"updated_at":"2026-11-29T09:00:00Z","user":{"login":"kazan-agent","type":"User"},
                  "head":{"ref":"claude/menu","sha":"%s","label":"acme:claude/menu"},
                  "base":{"ref":"main","sha":"%s"},"html_url":"https://github.com/%s/pull/%d"}}
                """.formatted(action, NUMBER, beforeField, GithubWebhookMocks.INSTALLATION_ID, repository, NUMBER,
                headSha, "b".repeat(40), repository, NUMBER);
    }

    // ── Reads ───────────────────────────────────────────────────────────────

    private String headOf(UUID pullRequestId) {
        return jdbcTemplate.queryForObject("SELECT head_sha FROM kaya.agent_pull_requests WHERE id = ?",
                String.class, pullRequestId);
    }

    private Integer pushesOf(UUID pullRequestId) {
        return jdbcTemplate.queryForObject("SELECT fix_runs_used FROM kaya.agent_pull_requests WHERE id = ?",
                Integer.class, pullRequestId);
    }

    private long deliveriesOf(UUID pullRequestId) {
        return count("SELECT count(*) FROM kaya.agent_pull_request_deliveries WHERE agent_pull_request_id = ?",
                pullRequestId);
    }

    // ── Fixtures ────────────────────────────────────────────────────────────

    private String repository() {
        String repository = "korurlabs/loop-" + uniqueSuffix();
        repositories.add(repository);
        return repository;
    }

    /**
     * Records that a build run of an agent of the GitHub App's organization opened pull request
     * NUMBER of the repository for a ticket, after an approved plan, linked on head FIRST_SHA; returns
     * the pull request, which has no push allowance.
     */
    private UUID openedByAgentRun(String repository) {
        UUID organization = GITHUB_WEBHOOK_ORGANIZATION_ID;
        UUID owner = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", owner, owner + "@example.test");
        userIds.add(owner);
        UUID agent = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO shrine.users (id, email, first_name, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id, agent_owner_user_id)
                VALUES (?, ?, ?, 'AGENT'::shrine_identity_user_kind_enum,
                        'CYBERSECURITY_ENGINEER'::shrine_identity_agent_role_enum,
                        'ROUTINE'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?, ?)
                """, agent, agent + "@example.test", "agent " + agent, organization, owner);
        userIds.add(agent);
        UUID boardId = UUID.randomUUID();
        String prefix = "W" + boardId.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                boardId, "board " + prefix, prefix, "board-" + boardId, organization);
        boardIds.add(boardId);
        // Kazan creates a board's backlog together with the board, and loading a ticket loads its board's
        // backlog with it; the ticket itself stays in no backlog.
        jdbcTemplate.update("INSERT INTO kazan.backlogs (id, board_id) VALUES (?, ?)", UUID.randomUUID(), boardId);
        UUID ticket = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, mission_rank, board_id, created_by_id)
                VALUES (?, 'ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'M'::kazan_mission_rank_enum, ?, ?)
                """, ticket, "KEY-" + ticket, boardId, owner);
        AgentTicketFixture.copyOf(jdbcTemplate, ticket);
        UUID planRun = insertRun(organization, ticket, agent, owner, "PLAN", null);
        UUID plan = AgentPlanFixture.insertApproved(jdbcTemplate, organization, ticket, agent, planRun, repository,
                "b".repeat(64), owner);
        UUID buildRun = insertRun(organization, ticket, agent, owner, "BUILD", plan);
        return jdbcTemplate.queryForObject("""
                INSERT INTO kaya.agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                              repository_full_name, number, url, head_branch,
                                                              head_sha)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'claude/menu', ?)
                RETURNING id
                """, UUID.class, organization, ticket, plan, buildRun, repository, NUMBER,
                "https://github.com/" + repository + "/pull/" + NUMBER, FIRST_SHA);
    }

    private UUID insertRun(UUID organization, UUID ticket, UUID agent, UUID owner, String kind, UUID plan) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO kaya.agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     plan_id, kind, state)
                VALUES (?, ?, ?, ?, ?, ?::kaya_agent_run_kind_enum,
                        'SUCCEEDED'::kaya_agent_run_state_enum)
                RETURNING id
                """, UUID.class, organization, ticket, agent, owner, plan, kind);
    }
}
