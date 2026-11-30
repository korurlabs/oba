package com.korur.oba.apps.kazan.pullrequestapproval.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import static org.mockito.Mockito.doReturn;

// 3. Java SDK
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalCheckAlertConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalCheckAlertService;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubApprovalCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;

/**
 * One round of the approval check alerts against the real schema. GitHub is played by the GitHub
 * client spies: one open pull request whose head carries a passing approval check that no stored
 * approval explains, and one whose check carries the ID of an approval stored for its head. No test
 * reaches GitHub.
 *
 * The unexplained check opens one P1 incident ticket, created by the Oba system actor on the board
 * the organization routes GitHub alerts to, and leaves one record of its check run; a second round
 * adds neither. The explained check raises nothing.
 */
class PullRequestApprovalCheckAlertIT extends AbstractAgentIT {

    @Autowired
    private PullRequestApprovalCheckAlertService pullRequestApprovalCheckAlertService;

    @Autowired
    private GithubClient githubClient;

    @Autowired
    private GithubApprovalsClient githubApprovalsClient;

    private Tenant tenant;
    private UUID boardId;
    private long unexplainedCheckRunId;
    private long explainedCheckRunId;
    private String unexplainedHeadSha;
    private String explainedHeadSha;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        String prefix = "R" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = UUID.fromString(read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id"));
        jdbcTemplate.update("INSERT INTO kazan.alert_routes (id, system_key, board_id, organization_id) "
                        + "VALUES (?, ?, ?, ?)", UUID.randomUUID(), PullRequestApprovalCheckAlertConstant.INCIDENT_SYSTEM,
                boardId, tenant.organization().getId());

        unexplainedCheckRunId = randomCheckRunId();
        explainedCheckRunId = randomCheckRunId();
        unexplainedHeadSha = randomSha();
        explainedHeadSha = randomSha();
        int unexplainedNumber = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
        int explainedNumber = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
        UUID approvalId = storeApproval(explainedNumber, explainedHeadSha);

        doReturn(List.of(pullRequest(unexplainedNumber, unexplainedHeadSha), pullRequest(explainedNumber,
                explainedHeadSha))).when(githubClient).listOpenPullRequests(APPROVAL_REPOSITORY);
        doReturn(List.of(new GithubApprovalCheckRunPayload(unexplainedCheckRunId, UUID.randomUUID().toString(),
                true))).when(githubApprovalsClient).listApprovalCheckRuns(APPROVAL_REPOSITORY, unexplainedHeadSha);
        doReturn(List.of(new GithubApprovalCheckRunPayload(explainedCheckRunId, approvalId.toString(), true)))
                .when(githubApprovalsClient).listApprovalCheckRuns(APPROVAL_REPOSITORY, explainedHeadSha);
    }

    private static long randomCheckRunId() {
        return ThreadLocalRandom.current().nextLong(1L, Long.MAX_VALUE);
    }

    private static String randomSha() {
        byte[] bytes = new byte[20];
        ThreadLocalRandom.current().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static GithubPullRequestPayload pullRequest(int number, String headSha) {
        return new GithubPullRequestPayload(number, "Sidebar refactor", GithubPullRequestState.OPEN, "pr-author",
                Instant.parse("2026-11-30T08:00:00Z"), "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number,
                "feature/sidebar", "main", headSha);
    }

    private UUID storeApproval(int number, String headSha) {
        UUID approvalId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.pull_request_approvals (id, repository_full_name, pr_number, head_sha, "
                        + "check_run_id, approved_at, organization_id, approved_by_user_id) "
                        + "VALUES (?, ?, ?, ?, ?, now(), ?, ?)", approvalId, APPROVAL_REPOSITORY, number, headSha,
                randomCheckRunId(), tenant.organization().getId(), tenant.member().getUser().getId());
        return approvalId;
    }

    private List<Map<String, Object>> incidentTickets(long checkRunId) {
        return jdbcTemplate.queryForList("SELECT t.priority::text AS priority, t.type::text AS type, "
                        + "a.type::text AS creator FROM kazan.tickets t "
                        + "JOIN kazan.system_actors a ON a.id = t.created_by_system_actor_id "
                        + "WHERE t.board_id = ? AND t.incident_key = ?", boardId,
                PullRequestApprovalCheckAlertConstant.INCIDENT_KEY_PREFIX + checkRunId);
    }

    private long claimRows(long checkRunId) {
        Long count = jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.pull_request_approval_check_alerts "
                + "WHERE check_run_id = ? AND organization_id = ?", Long.class, checkRunId,
                tenant.organization().getId());
        return count == null ? 0 : count;
    }

    @Test
    void reconcileChecks_passingCheckWithoutStoredApproval_opensOneIncidentAndRecordsOneClaim() {
        // Act
        int raised = pullRequestApprovalCheckAlertService.reconcileChecks(tenant.organization().getId(),
                APPROVAL_REPOSITORY);

        // Assert
        assertThat(raised).isEqualTo(1);
        List<Map<String, Object>> tickets = incidentTickets(unexplainedCheckRunId);
        assertThat(tickets).hasSize(1);
        assertThat(tickets.getFirst()).containsEntry("priority", "P1").containsEntry("type", "INCIDENT")
                .containsEntry("creator", "OBA");
        assertThat(claimRows(unexplainedCheckRunId)).isEqualTo(1);
        assertThat(incidentTickets(explainedCheckRunId)).isEmpty();
        assertThat(claimRows(explainedCheckRunId)).isZero();
    }

    @Test
    void reconcileChecks_secondRound_opensNoSecondIncidentAndRecordsNoSecondClaim() {
        // Arrange
        pullRequestApprovalCheckAlertService.reconcileChecks(tenant.organization().getId(), APPROVAL_REPOSITORY);

        // Act
        int raised = pullRequestApprovalCheckAlertService.reconcileChecks(tenant.organization().getId(),
                APPROVAL_REPOSITORY);

        // Assert
        assertThat(raised).isZero();
        assertThat(incidentTickets(unexplainedCheckRunId)).hasSize(1);
        assertThat(claimRows(unexplainedCheckRunId)).isEqualTo(1);
    }
}
