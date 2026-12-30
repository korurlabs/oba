package com.korur.oba.apps.kazan.pullrequestapproval.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;
import org.mockito.invocation.InvocationOnMock;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.support.AgentPlanFixture;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestPusherRepository;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubCommitListPayload;
import com.korur.oba.connect.github.dto.GithubCommitPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * The human approval of a pull request over HTTP against the real schema. GitHub is played by the
 * GitHub client spies: the tenant's organization stands for the one that owns the GitHub integration,
 * the pull request, its commits and its changed files are stubbed per test, and the approvals App
 * answers with a check run id. No test reaches GitHub.
 *
 * An approval binds one head commit: it is stored with its approver and posts the check run on that
 * commit only, so a push leaves the new head without a check until someone approves it again. An
 * approval whose check GitHub did not clearly confirm stays pending, and the next approval of the head
 * completes it under its first approver. Agents,
 * people without a GitHub login on their membership of that organization, anyone who opened,
 * pushed to or wrote a commit of the pull request, and the owners of the agents of the runs on it, the
 * run that opened it and every later run of its ticket, at each run and now, are refused, and nothing
 * is stored or posted for them. Another organization is answered as if GitHub
 * were not connected.
 */
class PullRequestApprovalIT extends AbstractAgentIT {

    private static final String APPROVALS = "/kazan/pull-request-approvals";
    private static final long CHECK_RUN_ID = 4012345678L;

    @Autowired
    private GithubClient githubClient;

    @Autowired
    private GithubApprovalsClient githubApprovalsClient;

    @Autowired
    private PullRequestPusherRepository pullRequestPusherRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Tenant tenant;
    private User approver;
    private String approverLogin;
    private String authorLogin;
    private String commitLogin;
    private int number;
    private String headSha;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        approver = tenant.member().getUser();
        approverLogin = "approver-" + uniqueSuffix();
        setGithubLogin(tenant.member(), approverLogin);
        authorLogin = "author-" + uniqueSuffix();
        commitLogin = "committer-" + uniqueSuffix();
        number = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
        headSha = randomSha();

        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        doReturn(true).when(githubApprovalsClient).isConfigured();
        doReturn(CHECK_RUN_ID).when(githubApprovalsClient)
                .createApprovalCheckRun(eq(APPROVAL_REPOSITORY), anyString(), anyString());
        doReturn(Optional.empty()).when(githubApprovalsClient)
                .findApprovalCheckRun(eq(APPROVAL_REPOSITORY), anyString(), anyString());
        stubPullRequest(authorLogin, headSha);
        stubCommits(commit(commitLogin));
        stubFiles("src/main/java/App.java");
    }

    private static String randomSha() {
        byte[] bytes = new byte[20];
        ThreadLocalRandom.current().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private void setGithubLogin(OrganizationMember membership, String githubLogin) {
        jdbcTemplate.update("UPDATE shrine.organization_members SET github_login = ? WHERE id = ?", githubLogin,
                membership.getId());
    }

    private void stubPullRequest(String pullRequestAuthorLogin, String pullRequestHeadSha) {
        GithubPullRequestPayload pullRequest = new GithubPullRequestPayload(number, "Sidebar refactor",
                GithubPullRequestState.OPEN, pullRequestAuthorLogin, "MEMBER", Instant.parse("2026-11-30T08:00:00Z"),
                "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number, "feature/sidebar", "main",
                pullRequestHeadSha, APPROVAL_REPOSITORY, null, "main", null, null, null, List.of());
        doReturn(Optional.of(pullRequest)).when(githubClient).getPullRequest(APPROVAL_REPOSITORY, number);
    }

    private static GithubCommitPayload commit(String commitAuthorLogin) {
        return new GithubCommitPayload(randomSha(), commitAuthorLogin, "Change");
    }

    private void stubCommits(GithubCommitPayload... commits) {
        doReturn(new GithubCommitListPayload(List.of(commits), true)).when(githubClient)
                .listPullRequestCommits(APPROVAL_REPOSITORY, number);
    }

    private static GithubPullRequestFileListPayload files(String... filenames) {
        List<GithubPullRequestFilePayload> files = new ArrayList<>();
        for (String filename : filenames) {
            files.add(new GithubPullRequestFilePayload(filename, null, "modified"));
        }
        return new GithubPullRequestFileListPayload(files, true);
    }

    private void stubFiles(String... filenames) {
        doReturn(files(filenames)).when(githubClient).listPullRequestFiles(APPROVAL_REPOSITORY, number);
    }

    /**
     * Records that a build run opened the pull request for a ticket of the tenant's organization, by an agent
     * the given person owned when the run was created and still owns. Returns the ticket.
     */
    private UUID openedByAgentRun(UUID agentOwnerUserId) {
        return openedByAgentRun(agentOwnerUserId, agentOwnerUserId);
    }

    /**
     * Records that a build run opened the pull request for a ticket of the tenant's organization. The run
     * records the first person as its agent's owner when it was created; the agent is owned by the second
     * now. The plan is by another agent, owned by the tenant's owner, whose plan run on the same ticket makes
     * the tenant's owner one of the people the approval check refuses as well. Returns the ticket, whose key
     * is {@link #ticketKey}.
     *
     * The runs, the approved plan and the pull request are written to agent work's own tables, as agent work
     * stores them, so the approval reads the owners through the reader agent work implements.
     */
    private UUID openedByAgentRun(UUID ownerAtTheRun, UUID ownerNow) {
        UUID organizationId = tenant.organization().getId();
        UUID plannerOwner = tenant.owner().getUser().getId();
        UUID planner = insertAgent(tenant, uniqueAgentName()).getId();
        UUID builder = insertAgent(tenant, uniqueAgentName()).getId();
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ? WHERE id = ?", plannerOwner, planner);
        jdbcTemplate.update("UPDATE shrine.users SET agent_owner_user_id = ? WHERE id = ?", ownerNow, builder);
        UUID boardId = UUID.randomUUID();
        String prefix = "T" + boardId.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbcTemplate.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                boardId, "board " + prefix, prefix, "board-" + boardId, organizationId);
        UUID ticketId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, mission_rank, board_id, created_by_id)
                VALUES (?, 'ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'M'::kazan_mission_rank_enum, ?, ?)
                """, ticketId, ticketKey(ticketId), boardId, tenant.owner().getUser().getId());
        UUID planRun = insertRun(ticketId, planner, plannerOwner, null, "PLAN");
        UUID plan = AgentPlanFixture.insertApproved(jdbcTemplate, organizationId, ticketId, planner, planRun,
                APPROVAL_REPOSITORY, "d".repeat(64), plannerOwner);
        UUID buildRun = insertRun(ticketId, builder, ownerAtTheRun, plan, "BUILD");
        jdbcTemplate.update("""
                INSERT INTO skills.agent_pull_requests (repository_full_name, number, url, head_branch, organization_id,
                                                      ticket_id, plan_id, agent_run_id)
                VALUES (?, ?, ?, 'claude/agent', ?, ?, ?, ?)
                """, APPROVAL_REPOSITORY, number, "https://github.com/" + APPROVAL_REPOSITORY + "/pull/" + number,
                organizationId, ticketId, plan, buildRun);
        return ticketId;
    }

    /** Stores a finished run of the agent on the ticket that records the given person as its agent's owner. */
    private UUID insertRun(UUID ticketId, UUID agentUserId, UUID ownerAtTheRun, UUID planId, String kind) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO skills.agent_runs (kind, state, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                             plan_id)
                VALUES (?::skills_agent_run_kind_enum, 'SUCCEEDED'::skills_agent_run_state_enum, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, kind, tenant.organization().getId(), ticketId, agentUserId, ownerAtTheRun, planId);
    }

    /**
     * Records that a fix run of the agent that opened the pull request pushed to it later, created while the
     * agent was given to the given person, as after a hand-over. A fix run names no pull request; its ticket
     * ties it to the one it pushes to.
     */
    private void pushedToByFixRun(UUID ticketId, UUID ownerAtTheRun) {
        jdbcTemplate.update("""
                INSERT INTO skills.agent_runs (kind, state, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                             plan_id)
                SELECT 'FIX'::skills_agent_run_kind_enum, 'SUCCEEDED'::skills_agent_run_state_enum, r.organization_id,
                       r.ticket_id, r.agent_user_id, ?, r.plan_id
                FROM skills.agent_runs r
                JOIN skills.agent_pull_requests p ON p.agent_run_id = r.id
                WHERE r.ticket_id = ?
                """, ownerAtTheRun, ticketId);
    }

    private static String ticketKey(UUID ticketId) {
        return "KEY-" + ticketId;
    }

    /** Records a webhook delivery that GitHub reported for the pull request, as the webhook listener stores it. */
    private void recordPusher(String senderLogin, String action) {
        recordPusher(APPROVAL_REPOSITORY, senderLogin, action);
    }

    /** Records a delivery that names the repository as the given spelling. */
    private void recordPusher(String repositoryFullName, String senderLogin, String action) {
        jdbcTemplate.update("""
                INSERT INTO kazan.pull_request_pushers
                    (repository_full_name, pr_number, sender_login, head_sha, github_delivery_id, action, received_at,
                     organization_id)
                VALUES (?, ?, ?, ?, ?, ?::kazan_pull_request_pusher_action_enum, now(), ?)
                """, repositoryFullName, number, senderLogin, headSha, UUID.randomUUID().toString(), action,
                tenant.organization().getId());
    }

    private static String approveBody(int pullRequestNumber, String sha) {
        return "{\"repository\":\"" + APPROVAL_REPOSITORY + "\",\"number\":" + pullRequestNumber
                + ",\"headSha\":\"" + sha + "\"}";
    }

    private ResultActions approve(RequestPostProcessor jwt, String sha) throws Exception {
        return mockMvc.perform(in(tenant, post(APPROVALS), jwt, approveBody(number, sha)));
    }

    private MockHttpServletRequestBuilder viewRequest() {
        return get(APPROVALS).param("repository", APPROVAL_REPOSITORY).param("number", String.valueOf(number));
    }

    private ResultActions view(RequestPostProcessor jwt) throws Exception {
        return mockMvc.perform(in(tenant, viewRequest(), jwt, null));
    }

    private long approvals() {
        return count("SELECT count(*) FROM kazan.pull_request_approvals WHERE repository_full_name = ? AND pr_number = ?",
                APPROVAL_REPOSITORY, number);
    }

    private long approvalsOf(String sha) {
        return count("SELECT count(*) FROM kazan.pull_request_approvals WHERE repository_full_name = ? AND pr_number = ? "
                + "AND head_sha = ?", APPROVAL_REPOSITORY, number, sha);
    }

    private static List<String> warningsOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data.warnings");
    }

    private static Map<String, Object> errorValuesOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.error.errorValues");
    }

    /** Waits until a session of this database waits on a lock the given backend holds. */
    private void awaitBlockedBy(int holderPid) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (count("SELECT count(*) FROM pg_stat_activity WHERE ? = ANY (pg_blocking_pids(pid))", holderPid) == 0) {
            assertTrue(System.nanoTime() < deadline, "waiting for a session blocked by backend " + holderPid);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        }
    }

    /** Holds the test's transaction open until the test releases it, at most a minute. */
    private static void awaitOrFail(CountDownLatch latch) {
        try {
            if (!latch.await(60, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the test never released its transaction");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private void verifyNoCheckRunPosted() {
        verify(githubApprovalsClient, never()).createApprovalCheckRun(anyString(), anyString(), anyString());
    }

    private void verifyGithubNotRead() {
        verify(githubClient, never()).getPullRequest(anyString(), anyInt());
    }

    @Test
    void approve_byMemberWithLogin_storesTheApprovalAndPostsTheCheckOnTheHead() throws Exception {
        MvcResult result = approve(jwtOf(approver), headSha)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.repositoryFullName").value(APPROVAL_REPOSITORY))
                .andExpect(jsonPath("$.data.number").value(number))
                .andExpect(jsonPath("$.data.headSha").value(headSha))
                .andExpect(jsonPath("$.data.checkRunId").value(CHECK_RUN_ID))
                .andExpect(jsonPath("$.data.approvedById").value(approver.getId().toString()))
                .andReturn();
        String approvalId = read(result, "$.data.id");

        verify(githubApprovalsClient).createApprovalCheckRun(APPROVAL_REPOSITORY, headSha, approvalId);
        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT organization_id, approved_by_user_id, head_sha, "
                + "check_run_id FROM kazan.pull_request_approvals WHERE id = ?::uuid", approvalId);
        assertEquals(tenant.organization().getId(), row.get("organization_id"));
        assertEquals(approver.getId(), row.get("approved_by_user_id"));
        assertEquals(headSha, row.get("head_sha"));
        assertEquals(CHECK_RUN_ID, row.get("check_run_id"));

        setGithubLogin(tenant.admin(), "admin-" + uniqueSuffix());
        view(jwtOf(tenant.admin().getUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approval.id").value(approvalId))
                .andExpect(jsonPath("$.data.canApprove").value(false))
                .andExpect(jsonPath("$.data.reason").value("ALREADY_APPROVED"));
    }

    @Test
    void approve_headApprovedAlready_answers409DuplicateAndPostsNoSecondCheck() throws Exception {
        setGithubLogin(tenant.admin(), "admin-" + uniqueSuffix());
        approve(jwtOf(approver), headSha).andExpect(status().isCreated());

        approve(jwtOf(tenant.admin().getUser()), headSha)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("GEN_STA_004"))
                .andExpect(jsonPath("$.error.errorValues.headSha").value(headSha));

        assertEquals(1L, approvals());
        verify(githubApprovalsClient, times(1)).createApprovalCheckRun(anyString(), anyString(), anyString());
    }

    @Test
    void approve_byAgent_answers403AgentActionRefusedAndStoresNothing() throws Exception {
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        String token = issueToken(tenant, agentId);

        mockMvc.perform(post(APPROVALS)
                        .header("Authorization", "Bearer " + token)
                        .header("X-Organization-ID", tenant.id())
                        .contentType("application/json").content(approveBody(number, headSha)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                .andExpect(jsonPath("$.error.errorValues.action").value("PULL_REQUEST_APPROVE"));
        mockMvc.perform(viewRequest()
                        .header("Authorization", "Bearer " + token)
                        .header("X-Organization-ID", tenant.id()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"));

        assertEquals(0L, approvals());
        verifyGithubNotRead();
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_byPullRequestAuthor_answers403PullRequestAuthor() throws Exception {
        stubPullRequest(approverLogin.toUpperCase(), headSha);

        approve(jwtOf(approver), headSha)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("PULL_REQUEST_AUTHOR"));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_byRecordedPusher_answers403PusherAndTheViewSaysWhy() throws Exception {
        recordPusher(authorLogin, "OPENED");
        recordPusher(approverLogin.toUpperCase(), "SYNCHRONIZE");

        view(jwtOf(approver))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canApprove").value(false))
                .andExpect(jsonPath("$.data.reason").value("PUSHER"));
        approve(jwtOf(approver), headSha)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("PUSHER"));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_byCommitAuthor_answers403CommitAuthor() throws Exception {
        stubCommits(commit(commitLogin), commit(approverLogin));

        approve(jwtOf(approver), headSha)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("COMMIT_AUTHOR"));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_byCommitAuthorUnderALoginInAnotherCase_answers403CommitAuthor() throws Exception {
        stubCommits(commit(commitLogin), commit(approverLogin.toUpperCase()));

        approve(jwtOf(approver), headSha)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("COMMIT_AUTHOR"));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_byPusherRecordedUnderTheRepositorySpelledInAnotherCase_answers403Pusher() throws Exception {
        recordPusher(APPROVAL_REPOSITORY.toUpperCase(), approverLogin.toUpperCase(), "SYNCHRONIZE");
        String otherSpelling = Character.toUpperCase(APPROVAL_REPOSITORY.charAt(0)) + APPROVAL_REPOSITORY.substring(1);

        assertEquals(List.of(approverLogin.toUpperCase()), pullRequestPusherRepository.findSenderLogins(
                tenant.organization().getId(), otherSpelling, number));
        approve(jwtOf(approver), headSha)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("PUSHER"));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_byOwnerOfTheAgentWhoseRunOpenedThePullRequest_answers403AgentOwnerAndTheViewSaysWhy()
            throws Exception {
        UUID ticketId = openedByAgentRun(approver.getId());

        view(jwtOf(approver))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canApprove").value(false))
                .andExpect(jsonPath("$.data.reason").value("AGENT_OWNER"))
                .andExpect(jsonPath("$.data.linkedTicketKey").value(ticketKey(ticketId)));
        approve(jwtOf(approver), headSha)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("AGENT_OWNER"));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_byOwnerWhoGaveTheAgentAwayAfterItsRunOpenedThePullRequest_answers403AgentOwner() throws Exception {
        UUID ticketId = openedByAgentRun(approver.getId(), tenant.owner().getUser().getId());

        view(jwtOf(approver))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canApprove").value(false))
                .andExpect(jsonPath("$.data.reason").value("AGENT_OWNER"))
                .andExpect(jsonPath("$.data.linkedTicketKey").value(ticketKey(ticketId)));
        approve(jwtOf(approver), headSha)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("AGENT_OWNER"));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    /** Expects the view and the approval to refuse the person as an owner of an agent of a run on the pull request. */
    private void expectRefusedAsAgentOwner(User person, UUID ticketId) throws Exception {
        view(jwtOf(person))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canApprove").value(false))
                .andExpect(jsonPath("$.data.reason").value("AGENT_OWNER"))
                .andExpect(jsonPath("$.data.linkedTicketKey").value(ticketKey(ticketId)));
        approve(jwtOf(person), headSha)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("AGENT_OWNER"));
    }

    @Test
    void approve_byTheOwnerOfALaterFixRunAndByTheOwnerOfTheRunThatOpenedThePullRequest_answers403AgentOwnerToBoth()
            throws Exception {
        User openerOwner = tenant.admin().getUser();
        setGithubLogin(tenant.admin(), "opener-" + uniqueSuffix());
        UUID ticketId = openedByAgentRun(openerOwner.getId(), tenant.owner().getUser().getId());
        pushedToByFixRun(ticketId, approver.getId());

        expectRefusedAsAgentOwner(approver, ticketId);
        expectRefusedAsAgentOwner(openerOwner, ticketId);

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_byOwnerOfAnAgentDeletedSinceItsRunOpenedThePullRequest_answers403AgentOwner() throws Exception {
        UUID ticketId = openedByAgentRun(approver.getId());
        jdbcTemplate.update("UPDATE shrine.users SET deleted = TRUE WHERE id IN "
                + "(SELECT agent_user_id FROM skills.agent_runs WHERE ticket_id = ?)", ticketId);

        expectRefusedAsAgentOwner(approver, ticketId);

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_byThePersonWhoOwnsBothAgentsOfThePullRequest_answers403AgentOwner() throws Exception {
        User ownerOfBoth = tenant.owner().getUser();
        setGithubLogin(tenant.owner(), "owner-" + uniqueSuffix());
        UUID ticketId = openedByAgentRun(ownerOfBoth.getId());

        expectRefusedAsAgentOwner(ownerOfBoth, ticketId);

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_pullRequestOpenedByAnotherPersonsAgent_storesTheApprovalLinkedToTheTicket() throws Exception {
        UUID ticketId = openedByAgentRun(tenant.owner().getUser().getId());

        MvcResult result = approve(jwtOf(approver), headSha)
                .andExpect(status().isCreated())
                .andReturn();

        assertEquals(ticketId, jdbcTemplate.queryForObject("SELECT linked_ticket_id FROM kazan.pull_request_approvals "
                + "WHERE id = ?::uuid", UUID.class, read(result, "$.data.id")));
    }

    @Test
    void approve_commitWithoutAuthorLogin_answers422NamingTheCommit() throws Exception {
        GithubCommitPayload unknownAuthor = commit(null);
        stubCommits(commit(commitLogin), unknownAuthor);

        approve(jwtOf(approver), headSha)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.commitSha").value(unknownAuthor.sha()));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_headMovedSinceTheApproverLooked_answers409WithTheCurrentHead() throws Exception {
        String seenSha = randomSha();

        approve(jwtOf(approver), seenSha)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("GEN_STA_001"))
                .andExpect(jsonPath("$.error.errorValues.headSha").value(seenSha))
                .andExpect(jsonPath("$.error.errorValues.currentHeadSha").value(headSha));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_afterANewPush_theNewHeadHasNoCheckUntilItIsApprovedAgain() throws Exception {
        approve(jwtOf(approver), headSha).andExpect(status().isCreated());
        String pushedSha = randomSha();
        stubPullRequest(authorLogin, pushedSha);

        view(jwtOf(approver))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.headSha").value(pushedSha))
                .andExpect(jsonPath("$.data.approval").doesNotExist())
                .andExpect(jsonPath("$.data.canApprove").value(true));
        approve(jwtOf(approver), headSha)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("GEN_STA_001"))
                .andExpect(jsonPath("$.error.errorValues.currentHeadSha").value(pushedSha));
        verify(githubApprovalsClient, never()).createApprovalCheckRun(anyString(), eq(pushedSha), anyString());
        assertEquals(0L, approvalsOf(pushedSha));

        approve(jwtOf(approver), pushedSha)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.headSha").value(pushedSha));
        verify(githubApprovalsClient, times(1)).createApprovalCheckRun(eq(APPROVAL_REPOSITORY), eq(pushedSha),
                anyString());
        assertEquals(1L, approvalsOf(headSha));
        assertEquals(1L, approvalsOf(pushedSha));
    }

    @Test
    void approve_loginOnlyOnAMembershipOfAnotherOrganization_answers403NoGithubLogin() throws Exception {
        User person = createUser();
        createMember(tenant.organization(), person, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE);
        Tenant other = newTenant();
        OrganizationMember otherMembership = createMember(other.organization(), person, OrganizationMemberRole.OWNER,
                OrganizationMemberStatus.ACTIVE);
        setGithubLogin(otherMembership, "elsewhere-" + uniqueSuffix());

        view(jwtOf(person))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canApprove").value(false))
                .andExpect(jsonPath("$.data.reason").value("NO_GITHUB_LOGIN"));
        approve(jwtOf(person), headSha)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_012"))
                .andExpect(jsonPath("$.error.errorValues.reason").value("NO_GITHUB_LOGIN"));

        assertEquals(0L, approvals());
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_inAnotherOrganization_answers404GithubNotConfiguredAndReadsNoGithub() throws Exception {
        Tenant other = newTenant();
        OrganizationMember otherMembership = createMember(other.organization(), approver, OrganizationMemberRole.OWNER,
                OrganizationMemberStatus.ACTIVE);
        setGithubLogin(otherMembership, approverLogin);

        mockMvc.perform(in(other, post(APPROVALS), jwtOf(approver), approveBody(number, headSha)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_016"));
        mockMvc.perform(in(other, viewRequest(), jwtOf(approver), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_016"));

        assertEquals(0L, approvals());
        verifyGithubNotRead();
        verifyNoCheckRunPosted();
    }

    @Test
    void approve_repositoryNotInTheApprovalList_answers422AndReadsNoGithub() throws Exception {
        String body = "{\"repository\":\"korurlabs/unlisted\",\"number\":" + number + ",\"headSha\":\"" + headSha + "\"}";

        mockMvc.perform(in(tenant, post(APPROVALS), jwtOf(approver), body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.repository").value("korurlabs/unlisted"));

        verifyGithubNotRead();
        verifyNoCheckRunPosted();
    }

    /**
     * Both approvers read GitHub together. The one whose approval is stored first posts the check; the
     * other either hits the one-approval-per-head constraint, finds the head approved, or finds the first
     * approval still pending and completes it with the check GitHub lists once the first post is done. The
     * constraint answers that the head is approved when the first approval holds its check by then, else
     * to try again, naming only the head. In every order one approval is stored and one check posted.
     */
    @Test
    void approve_twoApproversAtOnce_storesOneApprovalAndPostsOneCheck() throws Exception {
        User secondApprover = tenant.admin().getUser();
        setGithubLogin(tenant.admin(), "admin-" + uniqueSuffix());
        CyclicBarrier bothReadGithub = new CyclicBarrier(2);
        GithubPullRequestFileListPayload changedFiles = files("src/main/java/App.java");
        doAnswer((InvocationOnMock invocation) -> {
            bothReadGithub.await(30, TimeUnit.SECONDS);
            return changedFiles;
        }).when(githubClient).listPullRequestFiles(APPROVAL_REPOSITORY, number);
        CountDownLatch checkPosted = new CountDownLatch(1);
        doAnswer((InvocationOnMock invocation) -> {
            checkPosted.countDown();
            return CHECK_RUN_ID;
        }).when(githubApprovalsClient).createApprovalCheckRun(eq(APPROVAL_REPOSITORY), eq(headSha), anyString());
        doAnswer((InvocationOnMock invocation) -> {
            assertTrue(checkPosted.await(30, TimeUnit.SECONDS));
            return Optional.of(CHECK_RUN_ID);
        }).when(githubApprovalsClient).findApprovalCheckRun(eq(APPROVAL_REPOSITORY), eq(headSha), anyString());

        List<MvcResult> results = runTogether(List.of(
                () -> approve(jwtOf(approver), headSha).andReturn(),
                () -> approve(jwtOf(secondApprover), headSha).andReturn()));

        assertEquals(1L, approvals());
        String approvalId = jdbcTemplate.queryForObject("SELECT id::text FROM kazan.pull_request_approvals "
                + "WHERE repository_full_name = ? AND pr_number = ?", String.class, APPROVAL_REPOSITORY, number);
        List<Integer> statuses = new ArrayList<>();
        for (MvcResult result : results) {
            statuses.add(result.getResponse().getStatus());
            if (result.getResponse().getStatus() == 201) {
                assertEquals(approvalId, read(result, "$.data.id"));
            } else {
                assertEquals(409, result.getResponse().getStatus(), statuses.toString());
                String code = read(result, "$.error.code");
                assertTrue(List.of("GEN_STA_004", "GEN_STA_001").contains(code), code);
                assertEquals(Map.of("headSha", headSha), errorValuesOf(result));
            }
        }
        assertTrue(statuses.contains(201), statuses.toString());
        verify(githubApprovalsClient, times(1)).createApprovalCheckRun(anyString(), anyString(), anyString());
        verify(githubApprovalsClient).createApprovalCheckRun(APPROVAL_REPOSITORY, headSha, approvalId);
    }

    /**
     * Another person's approval of the head is stored at the same moment and GitHub holds no check for it
     * yet. The test's own transaction stores it, still uncommitted while this request reads the head's
     * approval, and commits once this request's store waits on it, so the store hits the
     * one-approval-per-head constraint. The head is not approved yet and the other approval is removed
     * again if GitHub refuses its check, so the answer is a conflict to retry, naming only the head, and
     * the other approval stays as it is.
     */
    @Test
    void approve_whileAParallelApprovalOfTheHeadIsPending_answers409ToRetryAndKeepsThatApproval() throws Exception {
        User firstApprover = tenant.admin().getUser();
        UUID pendingId = UUID.randomUUID();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        MvcResult result;
        try {
            CountDownLatch stored = new CountDownLatch(1);
            CountDownLatch commit = new CountDownLatch(1);
            AtomicInteger holderPid = new AtomicInteger();
            Future<?> holder = pool.submit(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult((TransactionStatus transaction) -> {
                        holderPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
                        jdbcTemplate.update("""
                                INSERT INTO kazan.pull_request_approvals
                                    (id, repository_full_name, pr_number, head_sha, approved_at, organization_id,
                                     approved_by_user_id)
                                VALUES (?, ?, ?, ?, now(), ?, ?)
                                """, pendingId, APPROVAL_REPOSITORY, number, headSha,
                                tenant.organization().getId(), firstApprover.getId());
                        stored.countDown();
                        awaitOrFail(commit);
                    }));
            assertTrue(stored.await(30, TimeUnit.SECONDS), "the parallel approval is stored and not committed");
            Future<MvcResult> approval = pool.submit(() -> approve(jwtOf(approver), headSha).andReturn());
            awaitBlockedBy(holderPid.get());
            commit.countDown();
            holder.get(30, TimeUnit.SECONDS);
            result = approval.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertEquals(409, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertEquals("GEN_STA_001", read(result, "$.error.code"));
        assertEquals(Map.of("headSha", headSha), errorValuesOf(result));
        Map<String, Object> kept = jdbcTemplate.queryForMap("SELECT id, approved_by_user_id, check_run_id "
                + "FROM kazan.pull_request_approvals WHERE repository_full_name = ? AND pr_number = ?",
                APPROVAL_REPOSITORY, number);
        assertEquals(pendingId, kept.get("id"));
        assertEquals(firstApprover.getId(), kept.get("approved_by_user_id"));
        assertNull(kept.get("check_run_id"));
        verifyNoCheckRunPosted();
        verify(githubApprovalsClient, never()).findApprovalCheckRun(anyString(), anyString(), anyString());
    }

    @Test
    void approve_checkRunRefused_storesNothingAndTheApproverCanTryAgain() throws Exception {
        doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED))
                .when(githubApprovalsClient).createApprovalCheckRun(eq(APPROVAL_REPOSITORY), eq(headSha), anyString());

        approve(jwtOf(approver), headSha)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("GHB_UPS_002"));
        assertEquals(0L, approvals());
        verify(githubApprovalsClient, never()).findApprovalCheckRun(anyString(), anyString(), anyString());

        doReturn(CHECK_RUN_ID).when(githubApprovalsClient)
                .createApprovalCheckRun(eq(APPROVAL_REPOSITORY), eq(headSha), anyString());
        approve(jwtOf(approver), headSha).andExpect(status().isCreated());
        assertEquals(1L, approvals());
    }

    /**
     * While the first post is under way, another approval request finds the approval pending and
     * completes it with a check GitHub accepts; GitHub then refuses the first post. The approval stands
     * with that check, and the first approver is answered with it instead of a refusal.
     */
    @Test
    void approve_checkRunRefusedAfterAnotherRequestCompletedTheApproval_keepsTheApprovalWithThatCheck()
            throws Exception {
        long otherCheckRunId = CHECK_RUN_ID + 1;
        doAnswer((InvocationOnMock invocation) -> {
            jdbcTemplate.update("UPDATE kazan.pull_request_approvals SET check_run_id = ? WHERE id = ?::uuid",
                    otherCheckRunId, invocation.getArgument(2, String.class));
            throw new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED);
        }).when(githubApprovalsClient).createApprovalCheckRun(eq(APPROVAL_REPOSITORY), eq(headSha), anyString());

        MvcResult result = approve(jwtOf(approver), headSha)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.checkRunId").value(otherCheckRunId))
                .andExpect(jsonPath("$.data.approvedById").value(approver.getId().toString()))
                .andReturn();
        String approvalId = read(result, "$.data.id");

        assertEquals(1L, approvals());
        assertEquals(otherCheckRunId, jdbcTemplate.queryForObject("SELECT check_run_id FROM "
                + "kazan.pull_request_approvals WHERE id = ?::uuid", Long.class, approvalId));
        verify(githubApprovalsClient, never()).findApprovalCheckRun(anyString(), anyString(), anyString());
    }

    @Test
    void approve_checkRunAnswerUnclearAndNoCheckFound_keepsTheApprovalPendingAndTheNextApprovalCompletesIt()
            throws Exception {
        doThrow(new GithubOutcomeUnknownException()).when(githubApprovalsClient)
                .createApprovalCheckRun(eq(APPROVAL_REPOSITORY), eq(headSha), anyString());

        approve(jwtOf(approver), headSha)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("GHB_UPS_001"));

        Map<String, Object> pending = jdbcTemplate.queryForMap("SELECT id::text AS id, approved_by_user_id, "
                + "check_run_id FROM kazan.pull_request_approvals WHERE repository_full_name = ? AND pr_number = ?",
                APPROVAL_REPOSITORY, number);
        String approvalId = (String) pending.get("id");
        assertEquals(approver.getId(), pending.get("approved_by_user_id"));
        assertNull(pending.get("check_run_id"));
        verify(githubApprovalsClient).findApprovalCheckRun(APPROVAL_REPOSITORY, headSha, approvalId);

        User secondApprover = tenant.admin().getUser();
        setGithubLogin(tenant.admin(), "admin-" + uniqueSuffix());
        view(jwtOf(secondApprover))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approval.id").value(approvalId))
                .andExpect(jsonPath("$.data.approval.checkRunId").doesNotExist())
                .andExpect(jsonPath("$.data.canApprove").value(true));

        doReturn(CHECK_RUN_ID).when(githubApprovalsClient)
                .createApprovalCheckRun(APPROVAL_REPOSITORY, headSha, approvalId);
        approve(jwtOf(secondApprover), headSha)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(approvalId))
                .andExpect(jsonPath("$.data.checkRunId").value(CHECK_RUN_ID))
                .andExpect(jsonPath("$.data.approvedById").value(approver.getId().toString()));

        assertEquals(1L, approvals());
        assertEquals(CHECK_RUN_ID, jdbcTemplate.queryForObject("SELECT check_run_id FROM kazan.pull_request_approvals "
                + "WHERE id = ?::uuid", Long.class, approvalId));
        verify(githubApprovalsClient, times(2)).createApprovalCheckRun(APPROVAL_REPOSITORY, headSha, approvalId);
        verify(githubApprovalsClient, times(2)).findApprovalCheckRun(APPROVAL_REPOSITORY, headSha, approvalId);
        view(jwtOf(secondApprover))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canApprove").value(false))
                .andExpect(jsonPath("$.data.reason").value("ALREADY_APPROVED"));
    }

    @Test
    void approve_approvalsAppNotConfigured_answers500AndReadsNoGithub() throws Exception {
        doReturn(false).when(githubApprovalsClient).isConfigured();

        approve(jwtOf(approver), headSha)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("GHB_INT_001"));

        assertEquals(0L, approvals());
        verifyGithubNotRead();
        verifyNoCheckRunPosted();
    }

    @Test
    void getApprovalView_listsTheChangedAgentConfigPathsAsWarningsAndTheApprovalKeepsThem() throws Exception {
        stubFiles(".github/workflows/ci.yml", "src/main/java/App.java", "tools/.claude/settings.json",
                "docs/AGENTS.md", "README.md");
        List<String> warnings = List.of(".github/workflows/ci.yml", "tools/.claude/settings.json", "docs/AGENTS.md");

        view(jwtOf(approver))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.headSha").value(headSha))
                .andExpect(jsonPath("$.data.authorLogin").value(authorLogin))
                .andExpect(jsonPath("$.data.commitAuthorLogins[0]").value(commitLogin))
                .andExpect(jsonPath("$.data.changedFilesComplete").value(true))
                .andExpect(jsonPath("$.data.approval").doesNotExist())
                .andExpect(jsonPath("$.data.canApprove").value(true))
                .andExpect(jsonPath("$.data.reason").doesNotExist())
                .andExpect((MvcResult viewed) -> assertEquals(warnings, warningsOf(viewed)));
        MvcResult result = approve(jwtOf(approver), headSha)
                .andExpect(status().isCreated())
                .andReturn();

        assertEquals(warnings, warningsOf(result));

        List<String> stored = jdbcTemplate.queryForList("SELECT unnest(warnings) FROM kazan.pull_request_approvals "
                + "WHERE id = ?::uuid", String.class, read(result, "$.data.id"));
        assertEquals(warnings, stored);
    }

    /** Starts every call at the same moment and returns the results in call order. */
    private static <T> List<T> runTogether(List<Callable<T>> calls) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(calls.size());
        CountDownLatch ready = new CountDownLatch(calls.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> call : calls) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    go.await();
                    return call.call();
                }));
            }
            assertTrue(ready.await(30, TimeUnit.SECONDS));
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }
}
