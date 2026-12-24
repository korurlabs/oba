package com.korur.oba.apps.kazan.pullrequestapproval.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import static org.mockito.Mockito.doReturn;

// 3. Java SDK
import java.sql.Timestamp;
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
import com.korur.oba.connect.github.dto.GithubApprovalCheckRunListPayload;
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
 * adds neither. The explained check raises nothing. A head with more check runs than are read opens
 * one incident of its own, also across rounds. Each completed round stores the repository's mark,
 * and the next round reads the closed pull requests from there.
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
        doReturn(List.of()).when(githubClient)
                .listClosedPullRequestsUpdatedSince(eq(APPROVAL_REPOSITORY), any(Instant.class));
        doReturn(new GithubApprovalCheckRunListPayload(List.of(new GithubApprovalCheckRunPayload(unexplainedCheckRunId,
                UUID.randomUUID().toString(), true)), true))
                .when(githubApprovalsClient).listApprovalCheckRuns(APPROVAL_REPOSITORY, unexplainedHeadSha);
        doReturn(new GithubApprovalCheckRunListPayload(List.of(new GithubApprovalCheckRunPayload(explainedCheckRunId,
                approvalId.toString(), true)), true))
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
                "MEMBER", Instant.parse("2026-11-30T08:00:00Z"),
                "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number, "feature/sidebar", "main", headSha,
                APPROVAL_REPOSITORY, null, "main", null, null, null, List.of());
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
        return incidentTickets(PullRequestApprovalCheckAlertConstant.INCIDENT_KEY_PREFIX + checkRunId);
    }

    private List<Map<String, Object>> incidentTickets(String incidentKey) {
        return jdbcTemplate.queryForList("SELECT t.priority::text AS priority, t.type::text AS type, "
                        + "a.type::text AS creator FROM kazan.tickets t "
                        + "JOIN kazan.system_actors a ON a.id = t.created_by_system_actor_id "
                        + "WHERE t.board_id = ? AND t.incident_key = ?", boardId, incidentKey);
    }

    private long headClaimRows(String headSha) {
        Long count = jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.pull_request_approval_check_alerts "
                + "WHERE check_run_id IS NULL AND head_sha = ? AND organization_id = ?", Long.class, headSha,
                tenant.organization().getId());
        return count == null ? 0 : count;
    }

    private long claimRows(long checkRunId) {
        Long count = jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.pull_request_approval_check_alerts "
                + "WHERE check_run_id = ? AND organization_id = ?", Long.class, checkRunId,
                tenant.organization().getId());
        return count == null ? 0 : count;
    }

    private List<Instant> marks() {
        return jdbcTemplate.queryForList("SELECT checked_until FROM kazan.pull_request_approval_check_marks "
                        + "WHERE organization_id = ? AND repository_full_name = ?", Timestamp.class,
                tenant.organization().getId(), APPROVAL_REPOSITORY).stream()
                .map(Timestamp::toInstant)
                .toList();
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

    @Test
    void reconcileChecks_headOverTheReadLimit_opensOneIncidentAndRecordsOneHeadClaimAcrossRounds() {
        // Arrange
        doReturn(new GithubApprovalCheckRunListPayload(List.of(), false))
                .when(githubApprovalsClient).listApprovalCheckRuns(APPROVAL_REPOSITORY, unexplainedHeadSha);

        // Act
        int firstRound = pullRequestApprovalCheckAlertService.reconcileChecks(tenant.organization().getId(),
                APPROVAL_REPOSITORY);
        int secondRound = pullRequestApprovalCheckAlertService.reconcileChecks(tenant.organization().getId(),
                APPROVAL_REPOSITORY);

        // Assert
        assertThat(firstRound).isEqualTo(1);
        assertThat(secondRound).isZero();
        List<Map<String, Object>> tickets =
                incidentTickets(PullRequestApprovalCheckAlertConstant.LIMIT_INCIDENT_KEY_PREFIX + unexplainedHeadSha);
        assertThat(tickets).hasSize(1);
        assertThat(tickets.getFirst()).containsEntry("priority", "P1").containsEntry("creator", "OBA");
        assertThat(headClaimRows(unexplainedHeadSha)).isEqualTo(1);
    }

    @Test
    void reconcileChecks_completedRounds_storeTheMarkAndAdvanceItAndTheNextRoundReadsFromIt() {
        // Arrange
        Instant beforeFirstRound = Instant.now().minusSeconds(1);
        pullRequestApprovalCheckAlertService.reconcileChecks(tenant.organization().getId(), APPROVAL_REPOSITORY);
        List<Instant> firstMarks = marks();

        // Act
        pullRequestApprovalCheckAlertService.reconcileChecks(tenant.organization().getId(), APPROVAL_REPOSITORY);

        // Assert
        assertThat(firstMarks).hasSize(1);
        assertThat(firstMarks.getFirst()).isAfter(beforeFirstRound);
        List<Instant> secondMarks = marks();
        assertThat(secondMarks).hasSize(1);
        assertThat(secondMarks.getFirst()).isAfter(firstMarks.getFirst());
        verify(githubClient).listClosedPullRequestsUpdatedSince(APPROVAL_REPOSITORY,
                firstMarks.getFirst().minus(PullRequestApprovalCheckAlertConstant.CLOSED_READ_OVERLAP));
    }
}
