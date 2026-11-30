package com.korur.oba.apps.kazan.agentrun.listener.integration;

// 1. Framework-level
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GitHub deliveries of pull request pushes end to end, signed as GitHub signs them, through the
 * webhook controller and the listener of agent runs to the database: every opened pull request of
 * the installation gets its pusher recorded, linked to an agent run or not; a linked one also gets
 * its head. A redelivery of the same delivery id records nothing twice and never moves the head
 * back to the commit it named.
 */
class AgentRunGithubWebhookIT extends ObaIntegrationTest {

    private static final String WEBHOOK = "/kazan/integrations/github";
    private static final int NUMBER = 17;
    private static final String FIRST_SHA = "1111111111111111111111111111111111111111";
    private static final String SECOND_SHA = "2222222222222222222222222222222222222222";

    private final List<String> repositories = new ArrayList<>();
    private final List<UUID> boardIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (String repository : repositories) {
            jdbcTemplate.update("DELETE FROM kazan.pull_request_pushers WHERE repository_full_name = ?", repository);
        }
        for (UUID boardId : boardIds) {
            String tickets = "SELECT id FROM kazan.tickets WHERE board_id = ?";
            jdbcTemplate.update("DELETE FROM kazan.ticket_agent_pull_requests WHERE ticket_id IN (" + tickets + ")",
                    boardId);
            jdbcTemplate.update("DELETE FROM kazan.ticket_agent_plans WHERE ticket_id IN (" + tickets + ")", boardId);
            jdbcTemplate.update("DELETE FROM kazan.ticket_agent_runs WHERE ticket_id IN (" + tickets + ")", boardId);
            jdbcTemplate.update("DELETE FROM kazan.tickets WHERE board_id = ?", boardId);
            jdbcTemplate.update("DELETE FROM kazan.boards WHERE id = ?", boardId);
        }
        for (UUID userId : userIds) {
            jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", userId);
        }
    }

    @Test
    void openedDelivery_linkedPullRequest_recordsThePusherAndTheHead() throws Exception {
        // Arrange
        String repository = repository();
        UUID pullRequestId = openedByAgentRun(repository);
        String deliveryId = UUID.randomUUID().toString();

        // Act
        deliver(deliveryId, pullRequest("opened", repository, FIRST_SHA));

        // Assert
        assertThat(pushers(repository)).containsExactly(Map.of("action", "OPENED", "sender_login", "ada-dev",
                "head_sha", FIRST_SHA, "github_delivery_id", deliveryId));
        assertThat(headOf(pullRequestId)).isEqualTo(FIRST_SHA);
        assertThat(deliveriesOf(pullRequestId)).isEqualTo(1);
    }

    @Test
    void openedDelivery_unlinkedPullRequest_recordsOnlyThePusher() throws Exception {
        // Arrange
        String repository = repository();
        String deliveryId = UUID.randomUUID().toString();

        // Act
        deliver(deliveryId, pullRequest("opened", repository, FIRST_SHA));

        // Assert
        assertThat(pushers(repository)).containsExactly(Map.of("action", "OPENED", "sender_login", "ada-dev",
                "head_sha", FIRST_SHA, "github_delivery_id", deliveryId));
        assertThat(count("SELECT count(*) FROM kazan.ticket_agent_pull_requests WHERE repository_full_name = ?",
                repository)).isZero();
    }

    @Test
    void redelivery_ofAnOlderPush_recordsNothingTwiceAndKeepsTheNewerHead() throws Exception {
        // Arrange
        String repository = repository();
        UUID pullRequestId = openedByAgentRun(repository);
        String opened = UUID.randomUUID().toString();
        String pushed = UUID.randomUUID().toString();
        deliver(opened, pullRequest("opened", repository, FIRST_SHA));
        deliver(pushed, pullRequest("synchronize", repository, SECOND_SHA));

        // Act
        deliver(opened, pullRequest("opened", repository, FIRST_SHA));

        // Assert
        assertThat(pushers(repository)).extracting((Map<String, Object> row) -> row.get("github_delivery_id"))
                .containsExactlyInAnyOrder(opened, pushed);
        assertThat(headOf(pullRequestId)).isEqualTo(SECOND_SHA);
        assertThat(deliveriesOf(pullRequestId)).isEqualTo(2);
    }

    @Test
    void redelivery_unlinkedPullRequest_recordsThePusherOnce() throws Exception {
        // Arrange
        String repository = repository();
        String deliveryId = UUID.randomUUID().toString();
        deliver(deliveryId, pullRequest("opened", repository, FIRST_SHA));

        // Act
        deliver(deliveryId, pullRequest("opened", repository, FIRST_SHA));

        // Assert
        assertThat(pushers(repository)).hasSize(1);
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

    /** A pull_request delivery of the App's installation, sent by ada-dev, for pull request NUMBER. */
    private static String pullRequest(String action, String repository, String headSha) {
        return """
                {"action":"%s","number":%d,"installation":{"id":%s,"node_id":"MDIz"},
                 "repository":{"id":42,"full_name":"%s","private":true,"default_branch":"main"},
                 "sender":{"login":"ada-dev","type":"User","id":7},
                 "pull_request":{"number":%d,"title":"Fix the menu","state":"open","draft":false,
                  "merged_at":null,"updated_at":"2026-11-29T09:00:00Z","user":{"login":"kazan-agent","type":"User"},
                  "head":{"ref":"claude/menu","sha":"%s","label":"acme:claude/menu"},
                  "base":{"ref":"main","sha":"%s"},"html_url":"https://github.com/%s/pull/%d"}}
                """.formatted(action, NUMBER, GithubWebhookMocks.INSTALLATION_ID, repository, NUMBER, headSha,
                "b".repeat(40), repository, NUMBER);
    }

    // ── Reads ───────────────────────────────────────────────────────────────

    private List<Map<String, Object>> pushers(String repository) {
        return jdbcTemplate.queryForList("SELECT action::text AS action, sender_login, head_sha, github_delivery_id "
                + "FROM kazan.pull_request_pushers WHERE repository_full_name = ? AND pr_number = ? "
                + "AND organization_id = ?", repository, NUMBER, GITHUB_WEBHOOK_ORGANIZATION_ID);
    }

    private String headOf(UUID pullRequestId) {
        return jdbcTemplate.queryForObject("SELECT head_sha FROM kazan.ticket_agent_pull_requests WHERE id = ?",
                String.class, pullRequestId);
    }

    private long deliveriesOf(UUID pullRequestId) {
        return count("SELECT count(*) FROM kazan.agent_pull_request_deliveries WHERE agent_pull_request_id = ?",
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
     * NUMBER of the repository for a ticket, after an approved plan; returns the pull request.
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
        UUID ticket = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, mission_rank, board_id, created_by_id)
                VALUES (?, 'ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'M'::kazan_mission_rank_enum, ?, ?)
                """, ticket, "KEY-" + ticket, boardId, owner);
        UUID planRun = insertRun(organization, ticket, agent, owner, "PLAN", null);
        UUID plan = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.ticket_agent_plans (id, organization_id, ticket_id, agent_user_id, run_id, version_number,
                                                      repository_full_name, content, content_sha256, ticket_sha256, state)
                VALUES (?, ?, ?, ?, ?, 1, ?, 'plan', ?, ?, 'APPROVED'::kazan_ticket_agent_plan_state_enum)
                """, plan, organization, ticket, agent, planRun, repository, "a".repeat(64), "b".repeat(64));
        UUID buildRun = insertRun(organization, ticket, agent, owner, "BUILD", plan);
        return jdbcTemplate.queryForObject("""
                INSERT INTO kazan.ticket_agent_pull_requests (organization_id, ticket_id, plan_id, agent_run_id,
                                                              repository_full_name, number, url, head_branch)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'claude/menu')
                RETURNING id
                """, UUID.class, organization, ticket, plan, buildRun, repository, NUMBER,
                "https://github.com/" + repository + "/pull/" + NUMBER);
    }

    private UUID insertRun(UUID organization, UUID ticket, UUID agent, UUID owner, String kind, UUID plan) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO kazan.ticket_agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     plan_id, kind, state)
                VALUES (?, ?, ?, ?, ?, ?::kazan_ticket_agent_run_kind_enum,
                        'SUCCEEDED'::kazan_ticket_agent_run_state_enum)
                RETURNING id
                """, UUID.class, organization, ticket, agent, owner, plan, kind);
    }
}
