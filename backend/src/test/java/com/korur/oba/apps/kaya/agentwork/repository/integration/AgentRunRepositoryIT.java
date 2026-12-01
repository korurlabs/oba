package com.korur.oba.apps.kaya.agentwork.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.support.AgentTicketFixture;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the agent work entities and the lookup of the runs of a pull request against the
 * Flyway-migrated PostgreSQL schema. The round trips prove that every column maps, the JSON
 * snapshot of review comments and the text arrays included. The lookup is what the approval check
 * reads to refuse the owners of the agents of the run that opened a pull request and of every
 * other run of its ticket, both the owner each run recorded when it was created and the agent's
 * current owner.
 *
 * Each test creates its own organization, users, tickets and repository names with random ids and
 * removes them in the cleanup, so a database shared with a running backend is not disturbed.
 */
class AgentRunRepositoryIT extends ObaIntegrationTest {

    private static final int NUMBER = 7;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AgentRunRepository agentRunRepository;

    @Autowired
    private AgentPlanVersionRepository agentPlanVersionRepository;

    @Autowired
    private AgentPullRequestRepository agentPullRequestRepository;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> boardIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM kaya.agent_pull_requests WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM kaya.agent_plan_versions WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM kaya.agent_runs WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM kaya.plans WHERE organization_id = ?", id);
        }
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM kaya.agent_tickets WHERE organization_id = ?", id);
        }
        for (UUID id : boardIds) {
            jdbc.update("DELETE FROM kazan.tickets WHERE board_id = ?", id);
            jdbc.update("DELETE FROM kazan.boards WHERE id = ?", id);
        }
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
        for (UUID id : userIds) {
            jdbc.update("DELETE FROM shrine.users WHERE id = ?", id);
        }
    }

    private UUID organization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, 'itest organization', 'ACTIVE'::shrine_organization_status_enum)", id);
        organizationIds.add(id);
        return id;
    }

    private UUID human() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        userIds.add(id);
        return id;
    }

    private UUID agent(UUID organization, UUID ownerUserId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id, agent_owner_user_id)
                VALUES (?, ?, ?, 'AGENT'::shrine_identity_user_kind_enum,
                        'CYBERSECURITY_ENGINEER'::shrine_identity_agent_role_enum,
                        'ROUTINE'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?, ?)
                """, id, id + "@example.test", "agent " + id, organization, ownerUserId);
        userIds.add(id);
        return id;
    }

    private UUID ticket(UUID organization, UUID creator, String key) {
        UUID boardId = UUID.randomUUID();
        String prefix = "T" + boardId.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                boardId, "board " + prefix, prefix, "board-" + boardId, organization);
        boardIds.add(boardId);
        UUID ticketId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, key, type, mission_rank, board_id, created_by_id)
                VALUES (?, 'ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'M'::kazan_mission_rank_enum, ?, ?)
                """, ticketId, key, boardId, creator);
        AgentTicketFixture.copyOf(jdbc, ticketId);
        return ticketId;
    }

    private static String key() {
        return "KEY-" + UUID.randomUUID();
    }

    private static String repository() {
        return "example/" + UUID.randomUUID();
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    private UUID ownerOf(UUID agent) {
        return jdbc.queryForObject("SELECT agent_owner_user_id FROM shrine.users WHERE id = ?", UUID.class, agent);
    }

    /**
     * Saves a run that records the agent's owner at this moment, as a run is created.
     */
    private AgentRun run(UUID organization, UUID ticket, UUID agent, UUID plan, AgentRunKind kind, AgentRunState state) {
        return agentRunRepository.save(AgentRun.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .agentOwnerUserId(ownerOf(agent))
                .planId(plan)
                .kind(kind)
                .state(state)
                .build());
    }

    /**
     * The ticket's AGENT plan in Kaya's plan domain and one version of it.
     */
    private record KayaPlanVersion(UUID planId, UUID planVersionId) {
    }

    /**
     * Inserts the ticket's AGENT plan with one version, the plan and text people review.
     */
    private KayaPlanVersion kayaPlanVersion(UUID organization, UUID ticket, UUID agent, int number) {
        UUID repositoryId = jdbc.queryForObject("""
                INSERT INTO kaya.repositories (organization_id, name, remote_url) VALUES (?, 'repository', ?)
                RETURNING id
                """, UUID.class, organization, "https://github.com/" + repository());
        UUID planId = jdbc.queryForObject("""
                INSERT INTO kaya.plans (organization_id, repository_id, kind, ticket_id, title, latest_version_number,
                                        last_changed_at, user_id)
                VALUES (?, ?, 'AGENT'::plan_plan_kind_enum, ?, 'plan', ?, now(), ?)
                RETURNING id
                """, UUID.class, organization, repositoryId, ticket, number, agent);
        UUID planVersionId = jdbc.queryForObject("""
                INSERT INTO kaya.plan_versions (plan_id, number, source, content, content_sha256, line_count,
                                                captured_at)
                VALUES (?, ?, 'AGENT_RUN'::plan_plan_version_source_enum, 'plan', ?, 1, now())
                RETURNING id
                """, UUID.class, planId, number, "a".repeat(64));
        return new KayaPlanVersion(planId, planVersionId);
    }

    /**
     * Saves version 1 of the ticket's plan with what the plan run adds to it.
     */
    private AgentPlanVersion plan(UUID organization, UUID ticket, UUID agent, UUID run) {
        KayaPlanVersion kaya = kayaPlanVersion(organization, ticket, agent, 1);
        return agentPlanVersionRepository.save(AgentPlanVersion.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .runId(run)
                .planId(kaya.planId())
                .planVersionId(kaya.planVersionId())
                .versionNumber(1)
                .repositoryFullName("example/repository")
                .ticketSha256("b".repeat(64))
                .fileScope(new String[] {"backend/src/main/java/com/example/Service.java"})
                .build());
    }

    /**
     * Inserts the fix workflow file of an approved pack version, the row a run names once it is
     * served its workflow.
     */
    private UUID workflow(UUID organization, UUID proposer) {
        UUID packId = jdbc.queryForObject("INSERT INTO kaya.packs (organization_id, name) VALUES (?, 'agents') RETURNING id",
                UUID.class, organization);
        UUID versionId = jdbc.queryForObject("""
                INSERT INTO kaya.versions (organization_id, pack_id, number, status, proposed_by, source)
                VALUES (?, ?, 1, 'APPROVED'::version_version_status_enum, ?, 'SEED'::version_version_source_enum)
                RETURNING id
                """, UUID.class, organization, packId, proposer);
        byte[] content = "workflow".getBytes(StandardCharsets.UTF_8);
        UUID blobId = jdbc.queryForObject(
                "INSERT INTO kaya.blobs (organization_id, sha256, content, size) VALUES (?, ?, ?, ?) RETURNING id",
                UUID.class, organization, "c".repeat(64), content, content.length);
        return jdbc.queryForObject("""
                INSERT INTO kaya.workflows (organization_id, version_id, content_blob_id, relative_path, title)
                VALUES (?, ?, ?, 'agent-run-fix.md', 'Agent run fix')
                RETURNING id
                """, UUID.class, organization, versionId, blobId);
    }

    private AgentPullRequest pullRequest(UUID organization, UUID ticket, UUID plan, UUID agentRun, String repository,
                                         int number) {
        return agentPullRequestRepository.save(AgentPullRequest.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .planId(plan)
                .agentRunId(agentRun)
                .repositoryFullName(repository)
                .number(number)
                .url("https://github.com/" + repository + "/pull/" + number)
                .headBranch("claude/key-1")
                .build());
    }

    /**
     * A ticket with an approved plan by one agent and a build run of another agent that opened
     * pull request NUMBER of the repository.
     *
     * @return the build run
     */
    private AgentRun openedByBuildRun(UUID organization, UUID ticket, UUID planner, UUID builder, String repository) {
        AgentRun planRun = run(organization, ticket, planner, null, AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
        AgentPlanVersion plan = plan(organization, ticket, planner, planRun.getId());
        AgentRun buildRun = run(organization, ticket, builder, plan.getId(), AgentRunKind.BUILD, AgentRunState.SUCCEEDED);
        pullRequest(organization, ticket, plan.getId(), buildRun.getId(), repository, NUMBER);
        return buildRun;
    }

    @Test
    void save_fixRunWithEveryColumn_readsBackTheSameRun() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        AgentRun planRun = run(organization, ticket, agent, null, AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
        AgentPlanVersion plan = plan(organization, ticket, agent, planRun.getId());
        UUID workflow = workflow(organization, owner);
        List<AgentReviewComment> comments = List.of(
                new AgentReviewComment(AgentReviewCommentKind.REVIEW_COMMENT, 1873625419L,
                        "https://github.com/example/repository/pull/7#discussion_r1", "octocat", "src/App.java", 42,
                        "Ignore case here."),
                new AgentReviewComment(AgentReviewCommentKind.ISSUE_COMMENT, 2201L,
                        "https://github.com/example/repository/pull/7#issuecomment-2201", "octocat", null, null,
                        "Please add a test."));
        Instant at = now();

        // Act
        AgentRun saved = agentRunRepository.save(AgentRun.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .agentOwnerUserId(owner)
                .kind(AgentRunKind.FIX)
                .state(AgentRunState.FAILED)
                .planId(plan.getId())
                .workflowId(workflow)
                .reviewComments(comments)
                .sentByUserId(owner)
                .fireStatus(RoutineFireStatus.FIRED)
                .fireCount(2)
                .firedAt(at)
                .sessionId("session_01")
                .sessionUrl("https://claude.ai/code/session_01")
                .waitingForTicketId(ticket)
                .failureReason("REBASE_CONFLICT")
                .failureDetail("The default branch changed the same lines.")
                .deadlineAt(at)
                .startedAt(at)
                .finishedAt(at)
                .servedTitle("Title")
                .servedDescription("Description")
                .servedSha256("e".repeat(64))
                .build());
        AgentRun read = agentRunRepository.findById(saved.getId()).orElseThrow();

        // Assert
        assertThat(read).usingRecursiveComparison()
                .ignoringFields("createdAt", "updatedAt")
                .isEqualTo(saved);
        assertThat(read.getReviewComments()).containsExactlyElementsOf(comments);
        assertThat(read.getAgentOwnerUserId()).isEqualTo(owner);
        assertThat(read.getCreatedAt()).isNotNull();
    }

    @Test
    void save_runWithoutState_storesQueuedAndNoFire() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());

        // Act
        AgentRun saved = agentRunRepository.save(AgentRun.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .agentOwnerUserId(owner)
                .kind(AgentRunKind.PLAN)
                .build());

        // Assert
        AgentRun read = agentRunRepository.findById(saved.getId()).orElseThrow();
        assertThat(read.getState()).isEqualTo(AgentRunState.QUEUED);
        assertThat(read.getFireCount()).isZero();
        assertThat(read.getReviewComments()).isNull();
        assertThat(read.getFireStatus()).isNull();
    }

    @Test
    void save_planAndPullRequestWithEveryColumn_readBackTheSameRows() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        AgentRun planRun = run(organization, ticket, agent, null, AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
        AgentRun buildRun = run(organization, ticket, agent, null, AgentRunKind.BUILD, AgentRunState.SUCCEEDED);
        Instant at = now();
        List<AgentReviewComment> pending = List.of(new AgentReviewComment(AgentReviewCommentKind.REVIEW_COMMENT, 3301L,
                "https://github.com/example/repository/pull/7#discussion_r3301", "octocat", ".github/ci.yml", 3,
                "Run the tests twice."));

        // Act
        KayaPlanVersion kaya = kayaPlanVersion(organization, ticket, agent, 2);
        AgentPlanVersion plan = agentPlanVersionRepository.save(AgentPlanVersion.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .runId(planRun.getId())
                .planId(kaya.planId())
                .planVersionId(kaya.planVersionId())
                .versionNumber(2)
                .repositoryFullName("example/repository")
                .ticketSha256("b".repeat(64))
                .fileScope(new String[] {"backend/", "AGENTS.md"})
                .build());
        AgentPullRequest pullRequest = agentPullRequestRepository.save(AgentPullRequest.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .planId(plan.getId())
                .agentRunId(buildRun.getId())
                .repositoryFullName(repository())
                .number(NUMBER)
                .url("https://github.com/example/repository/pull/7")
                .headBranch("claude/key-1")
                .headSha("f".repeat(40))
                .authorLogin("octocat")
                .state(AgentPullRequestState.MERGED)
                .ciState(AgentPullRequestCiState.RED)
                .ciRoundsUsed(2)
                .fixRunsUsed(3)
                .lastCountingEventAt(at)
                .fixPending(true)
                .pendingReviewComments(pending)
                .pendingSentByUserId(owner)
                .headPushedAt(at)
                .heldRunKind(AgentRunKind.CI_FIX)
                .heldPaths(new String[] {".github/ci.yml"})
                .build());
        AgentPlanVersion readPlan = agentPlanVersionRepository.findById(plan.getId()).orElseThrow();
        AgentPullRequest readPullRequest = agentPullRequestRepository.findById(pullRequest.getId()).orElseThrow();

        // Assert
        assertThat(readPlan).usingRecursiveComparison()
                .ignoringFields("createdAt", "updatedAt")
                .isEqualTo(plan);
        assertThat(readPullRequest).usingRecursiveComparison()
                .ignoringFields("createdAt", "updatedAt")
                .isEqualTo(pullRequest);
        assertThat(readPlan.getFileScope()).containsExactly("backend/", "AGENTS.md");
        assertThat(readPullRequest.getPendingReviewComments()).containsExactlyElementsOf(pending);
        assertThat(readPullRequest.getHeldPaths()).containsExactly(".github/ci.yml");
    }

    @Test
    void save_pullRequestWithDefaults_storesOpenPendingAndNoHold() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        AgentRun planRun = run(organization, ticket, agent, null, AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
        AgentPlanVersion plan = plan(organization, ticket, agent, planRun.getId());
        AgentRun buildRun = run(organization, ticket, agent, plan.getId(), AgentRunKind.BUILD, AgentRunState.RUNNING);

        // Act
        AgentPullRequest saved = pullRequest(organization, ticket, plan.getId(), buildRun.getId(), repository(), NUMBER);

        // Assert
        AgentPullRequest read = agentPullRequestRepository.findById(saved.getId()).orElseThrow();
        assertThat(read.getState()).isEqualTo(AgentPullRequestState.OPEN);
        assertThat(read.getCiState()).isEqualTo(AgentPullRequestCiState.PENDING);
        assertThat(read.getCiRoundsUsed()).isZero();
        assertThat(read.getFixRunsUsed()).isZero();
        assertThat(read.isFixPending()).isFalse();
        assertThat(read.getHeldRunKind()).isNull();
        assertThat(read.getHeldPaths()).isNull();
    }

    /**
     * The row of one run among the runs of a pull request.
     */
    private static AgentRunOfPullRequestProjection rowOf(List<AgentRunOfPullRequestProjection> rows, AgentRun run) {
        return rows.stream()
                .filter((AgentRunOfPullRequestProjection row) -> row.getRunId().equals(run.getId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no row of run " + run.getId() + " among " + rows.size()));
    }

    private static List<UUID> runIdsOf(List<AgentRunOfPullRequestProjection> rows) {
        return rows.stream().map(AgentRunOfPullRequestProjection::getRunId).toList();
    }

    private AgentRun planRunOf(AgentRun buildRun) {
        UUID planRunId = agentPlanVersionRepository.findById(buildRun.getPlanId()).orElseThrow().getRunId();
        return agentRunRepository.findById(planRunId).orElseThrow();
    }

    private void giveAgentTo(UUID agent, UUID ownerUserId) {
        jdbc.update("UPDATE shrine.users SET agent_owner_user_id = ? WHERE id = ?", ownerUserId, agent);
    }

    @Test
    void findRunsOfPullRequest_buildRunOfAnotherAgentThanPlan_returnsThePlanAndBuildRunsWithTheirTicketAndOwners() {
        // Arrange
        UUID organization = organization();
        UUID plannerOwner = human();
        UUID builderOwner = human();
        UUID planner = agent(organization, plannerOwner);
        UUID builder = agent(organization, builderOwner);
        String key = key();
        UUID ticket = ticket(organization, plannerOwner, key);
        String repository = repository();
        AgentRun buildRun = openedByBuildRun(organization, ticket, planner, builder, repository);
        AgentRun planRun = planRunOf(buildRun);

        // Act
        List<AgentRunOfPullRequestProjection> rows = agentRunRepository.findRunsOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        assertThat(runIdsOf(rows)).containsExactlyInAnyOrder(planRun.getId(), buildRun.getId());
        AgentRunOfPullRequestProjection build = rowOf(rows, buildRun);
        assertThat(build.getAgentUserId()).isEqualTo(builder);
        assertThat(build.getTicketId()).isEqualTo(ticket);
        assertThat(build.getTicketKey()).isEqualTo(key);
        assertThat(build.getRunAgentOwnerUserId()).isEqualTo(builderOwner);
        assertThat(build.getCurrentAgentOwnerUserId()).isEqualTo(builderOwner);
        AgentRunOfPullRequestProjection plan = rowOf(rows, planRun);
        assertThat(plan.getAgentUserId()).isEqualTo(planner);
        assertThat(plan.getTicketId()).isEqualTo(ticket);
        assertThat(plan.getRunAgentOwnerUserId()).isEqualTo(plannerOwner);
    }

    @Test
    void findRunsOfPullRequest_fixAndCiFixRunsAfterTheAgentChangedHands_returnsEveryRunWithItsOwnerAtTheRun() {
        // Arrange
        UUID organization = organization();
        UUID openerOwner = human();
        UUID fixOwner = human();
        UUID ciFixOwner = human();
        UUID ownerNow = human();
        UUID agent = agent(organization, openerOwner);
        UUID ticket = ticket(organization, openerOwner, key());
        String repository = repository();
        AgentRun buildRun = openedByBuildRun(organization, ticket, agent, agent, repository);
        giveAgentTo(agent, fixOwner);
        AgentRun fixRun = run(organization, ticket, agent, buildRun.getPlanId(), AgentRunKind.FIX,
                AgentRunState.SUCCEEDED);
        giveAgentTo(agent, ciFixOwner);
        AgentRun ciFixRun = run(organization, ticket, agent, buildRun.getPlanId(), AgentRunKind.CI_FIX,
                AgentRunState.RUNNING);
        giveAgentTo(agent, ownerNow);
        UUID otherTicket = ticket(organization, openerOwner, key());
        AgentRun runOfOtherTicket = run(organization, otherTicket, agent, null, AgentRunKind.PLAN,
                AgentRunState.QUEUED);

        // Act
        List<AgentRunOfPullRequestProjection> rows = agentRunRepository.findRunsOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        assertThat(runIdsOf(rows)).containsExactlyInAnyOrder(planRunOf(buildRun).getId(), buildRun.getId(),
                fixRun.getId(), ciFixRun.getId());
        assertThat(runIdsOf(rows)).doesNotContain(runOfOtherTicket.getId());
        assertThat(rowOf(rows, buildRun).getRunAgentOwnerUserId()).isEqualTo(openerOwner);
        assertThat(rowOf(rows, fixRun).getRunAgentOwnerUserId()).isEqualTo(fixOwner);
        assertThat(rowOf(rows, ciFixRun).getRunAgentOwnerUserId()).isEqualTo(ciFixOwner);
        assertThat(rows).allSatisfy((AgentRunOfPullRequestProjection row) -> {
            assertThat(row.getTicketId()).isEqualTo(ticket);
            assertThat(row.getCurrentAgentOwnerUserId()).isEqualTo(ownerNow);
        });
    }

    @Test
    void findRunsOfPullRequest_agentGivenToAnotherOwnerSince_returnsTheOwnerAtTheRunAndTheCurrentOwner() {
        // Arrange
        UUID organization = organization();
        UUID ownerAtTheRun = human();
        UUID ownerNow = human();
        UUID agent = agent(organization, ownerAtTheRun);
        UUID ticket = ticket(organization, ownerAtTheRun, key());
        String repository = repository();
        AgentRun buildRun = openedByBuildRun(organization, ticket, agent, agent, repository);
        giveAgentTo(agent, ownerNow);

        // Act
        List<AgentRunOfPullRequestProjection> rows = agentRunRepository.findRunsOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        AgentRunOfPullRequestProjection build = rowOf(rows, buildRun);
        assertThat(build.getRunAgentOwnerUserId()).isEqualTo(ownerAtTheRun);
        assertThat(build.getCurrentAgentOwnerUserId()).isEqualTo(ownerNow);
    }

    @Test
    void findRunsOfPullRequest_repositorySpelledInAnotherCase_returnsTheRuns() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        String repository = "Example/Repository-" + UUID.randomUUID();
        AgentRun buildRun = openedByBuildRun(organization, ticket, agent, agent, repository);

        // Act
        List<AgentRunOfPullRequestProjection> rows = agentRunRepository.findRunsOfPullRequest(organization,
                repository.toLowerCase(), NUMBER);

        // Assert
        assertThat(runIdsOf(rows)).containsExactlyInAnyOrder(planRunOf(buildRun).getId(), buildRun.getId());
        assertThat(rowOf(rows, buildRun).getCurrentAgentOwnerUserId()).isEqualTo(owner);
    }

    @Test
    void findRunsOfPullRequest_noRunOpenedThePullRequest_returnsEmpty() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        String repository = repository();
        openedByBuildRun(organization, ticket, agent, agent, repository);

        // Act
        List<AgentRunOfPullRequestProjection> otherNumber = agentRunRepository.findRunsOfPullRequest(organization,
                repository, NUMBER + 1);
        List<AgentRunOfPullRequestProjection> otherRepository = agentRunRepository.findRunsOfPullRequest(
                organization, repository(), NUMBER);

        // Assert
        assertThat(otherNumber).isEmpty();
        assertThat(otherRepository).isEmpty();
    }

    @Test
    void findRunsOfPullRequest_pullRequestWithTheSameNumberInAnotherOrganization_returnsOnlyTheOwnRuns() {
        // Arrange
        UUID organization = organization();
        UUID otherOrganization = organization();
        UUID owner = human();
        UUID otherOwner = human();
        UUID agent = agent(organization, owner);
        UUID otherAgent = agent(otherOrganization, otherOwner);
        String repository = repository();
        String otherRepository = repository();
        AgentRun ownRun = openedByBuildRun(organization, ticket(organization, owner, key()), agent, agent,
                repository);
        AgentRun otherRun = openedByBuildRun(otherOrganization, ticket(otherOrganization, otherOwner, key()),
                otherAgent, otherAgent, otherRepository);

        // Act
        List<AgentRunOfPullRequestProjection> own = agentRunRepository.findRunsOfPullRequest(organization,
                repository, NUMBER);
        List<AgentRunOfPullRequestProjection> other = agentRunRepository.findRunsOfPullRequest(otherOrganization,
                otherRepository, NUMBER);
        List<AgentRunOfPullRequestProjection> ownAskedByOther = agentRunRepository.findRunsOfPullRequest(
                otherOrganization, repository, NUMBER);
        List<AgentRunOfPullRequestProjection> otherAskedByOwn = agentRunRepository.findRunsOfPullRequest(
                organization, otherRepository, NUMBER);

        // Assert
        assertThat(runIdsOf(own)).containsExactlyInAnyOrder(planRunOf(ownRun).getId(), ownRun.getId());
        assertThat(own).allSatisfy((AgentRunOfPullRequestProjection row) ->
                assertThat(row.getCurrentAgentOwnerUserId()).isEqualTo(owner));
        assertThat(runIdsOf(other)).containsExactlyInAnyOrder(planRunOf(otherRun).getId(), otherRun.getId());
        assertThat(other).allSatisfy((AgentRunOfPullRequestProjection row) ->
                assertThat(row.getCurrentAgentOwnerUserId()).isEqualTo(otherOwner));
        assertThat(ownAskedByOther).isEmpty();
        assertThat(otherAskedByOwn).isEmpty();
    }

    @Test
    void findRunsOfPullRequest_ticketAndAgentDeletedSince_stillReturnsTheKeyAndTheOwner() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        String key = key();
        UUID ticket = ticket(organization, owner, key);
        String repository = repository();
        AgentRun buildRun = openedByBuildRun(organization, ticket, agent, agent, repository);
        jdbc.update("UPDATE kazan.tickets SET deleted = TRUE WHERE id = ?", ticket);
        jdbc.update("UPDATE shrine.users SET deleted = TRUE WHERE id = ?", agent);

        // Act
        List<AgentRunOfPullRequestProjection> rows = agentRunRepository.findRunsOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        AgentRunOfPullRequestProjection build = rowOf(rows, buildRun);
        assertThat(build.getTicketKey()).isEqualTo(key);
        assertThat(build.getRunAgentOwnerUserId()).isEqualTo(owner);
        assertThat(build.getCurrentAgentOwnerUserId()).isEqualTo(owner);
    }

    @Test
    void findRunsOfPullRequest_agentOwnerRemovedSince_returnsTheOwnerAtTheRunAndNoCurrentOwner() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        String repository = repository();
        AgentRun buildRun = openedByBuildRun(organization, ticket, agent, agent, repository);
        giveAgentTo(agent, null);

        // Act
        List<AgentRunOfPullRequestProjection> rows = agentRunRepository.findRunsOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        AgentRunOfPullRequestProjection build = rowOf(rows, buildRun);
        assertThat(build.getRunAgentOwnerUserId()).isEqualTo(owner);
        assertThat(build.getCurrentAgentOwnerUserId()).isNull();
    }
}
