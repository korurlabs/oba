package com.korur.oba.apps.kazan.agentrun.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kazan.agentrun.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPullRequest;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.apps.kazan.agentrun.entity.AgentWorkflowVersion;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPlanState;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPullRequestState;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunState;
import com.korur.oba.apps.kazan.agentrun.repository.AgentPlanRepository;
import com.korur.oba.apps.kazan.agentrun.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kazan.agentrun.repository.AgentRunRepository;
import com.korur.oba.apps.kazan.agentrun.repository.AgentWorkflowVersionRepository;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the agent work entities and the lookup of the run that opened a pull request against the
 * Flyway-migrated PostgreSQL schema. The round trips prove that every column maps, the JSON
 * snapshot of review comments and the text arrays included. The lookup is what the approval check
 * reads to refuse the owner of the agent whose run opened a pull request, both the owner the run
 * recorded when it was created and the agent's current owner.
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
    private AgentPlanRepository agentPlanRepository;

    @Autowired
    private AgentPullRequestRepository agentPullRequestRepository;

    @Autowired
    private AgentWorkflowVersionRepository agentWorkflowVersionRepository;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> boardIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM kazan.ticket_agent_pull_requests WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM kazan.ticket_agent_plans WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM kazan.ticket_agent_runs WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM kazan.agent_workflow_versions WHERE organization_id = ?", id);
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

    private AgentPlan plan(UUID organization, UUID ticket, UUID agent, UUID run, AgentPlanState state) {
        return agentPlanRepository.save(AgentPlan.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .runId(run)
                .versionNumber(1)
                .repositoryFullName("example/repository")
                .content("plan")
                .contentSha256("a".repeat(64))
                .ticketSha256("b".repeat(64))
                .fileScope(new String[] {"backend/src/main/java/com/example/Service.java"})
                .state(state)
                .build());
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
        AgentPlan plan = plan(organization, ticket, planner, planRun.getId(), AgentPlanState.APPROVED);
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
        AgentPlan plan = plan(organization, ticket, agent, planRun.getId(), AgentPlanState.APPROVED);
        AgentWorkflowVersion workflow = agentWorkflowVersionRepository.save(AgentWorkflowVersion.builder()
                .organizationId(organization)
                .name("agent-run-fix")
                .versionNumber(1)
                .content("workflow")
                .contentSha256("c".repeat(64))
                .sourceCommit("d".repeat(40))
                .publishedByUserId(owner)
                .publishedAt(now())
                .build());
        List<AgentReviewComment> comments = List.of(
                new AgentReviewComment(1873625419L, "https://github.com/example/repository/pull/7#discussion_r1",
                        "octocat", "src/App.java", 42, "Ignore case here."),
                new AgentReviewComment(2201L, "https://github.com/example/repository/pull/7#issuecomment-2201",
                        "octocat", null, null, "Please add a test."));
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
                .workflowVersionId(workflow.getId())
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
        List<AgentReviewComment> pending = List.of(new AgentReviewComment(3301L,
                "https://github.com/example/repository/pull/7#discussion_r3301", "octocat", ".github/ci.yml", 3,
                "Run the tests twice."));

        // Act
        AgentPlan plan = agentPlanRepository.save(AgentPlan.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .runId(planRun.getId())
                .versionNumber(2)
                .repositoryFullName("example/repository")
                .content("plan text")
                .contentSha256("a".repeat(64))
                .ticketSha256("b".repeat(64))
                .fileScope(new String[] {"backend/", "AGENTS.md"})
                .state(AgentPlanState.REJECTED)
                .decidedByUserId(owner)
                .decidedAt(at)
                .decisionComment("Split the migration out.")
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
        AgentPlan readPlan = agentPlanRepository.findById(plan.getId()).orElseThrow();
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
        AgentPlan plan = plan(organization, ticket, agent, planRun.getId(), AgentPlanState.APPROVED);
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

    @Test
    void save_workflowVersion_readsBackTheSameVersionInactive() {
        // Arrange
        UUID organization = organization();
        UUID publisher = human();
        Instant at = now();

        // Act
        AgentWorkflowVersion saved = agentWorkflowVersionRepository.save(AgentWorkflowVersion.builder()
                .organizationId(organization)
                .name("agent-run-build")
                .versionNumber(3)
                .content("workflow text")
                .contentSha256("c".repeat(64))
                .sourceCommit("d".repeat(40))
                .publishedByUserId(publisher)
                .publishedAt(at)
                .build());

        // Assert
        AgentWorkflowVersion read = agentWorkflowVersionRepository.findById(saved.getId()).orElseThrow();
        assertThat(read).usingRecursiveComparison()
                .ignoringFields("createdAt", "updatedAt")
                .isEqualTo(saved);
        assertThat(read.isActive()).isFalse();
    }

    @Test
    void findRunOfPullRequest_buildRunOfAnotherAgentThanPlan_returnsTheBuildRunWithItsTicketAndOwner() {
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

        // Act
        Optional<AgentRunOfPullRequestProjection> found = agentRunRepository.findRunOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        assertThat(found).isPresent();
        assertThat(found.get().getRunId()).isEqualTo(buildRun.getId());
        assertThat(found.get().getAgentUserId()).isEqualTo(builder);
        assertThat(found.get().getTicketId()).isEqualTo(ticket);
        assertThat(found.get().getTicketKey()).isEqualTo(key);
        assertThat(found.get().getRunAgentOwnerUserId()).isEqualTo(builderOwner);
        assertThat(found.get().getCurrentAgentOwnerUserId()).isEqualTo(builderOwner);
    }

    @Test
    void findRunOfPullRequest_agentGivenToAnotherOwnerSince_returnsTheOwnerAtTheRunAndTheCurrentOwner() {
        // Arrange
        UUID organization = organization();
        UUID ownerAtTheRun = human();
        UUID ownerNow = human();
        UUID agent = agent(organization, ownerAtTheRun);
        UUID ticket = ticket(organization, ownerAtTheRun, key());
        String repository = repository();
        AgentRun buildRun = openedByBuildRun(organization, ticket, agent, agent, repository);
        jdbc.update("UPDATE shrine.users SET agent_owner_user_id = ? WHERE id = ?", ownerNow, agent);

        // Act
        Optional<AgentRunOfPullRequestProjection> found = agentRunRepository.findRunOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        assertThat(found).isPresent();
        assertThat(found.get().getRunId()).isEqualTo(buildRun.getId());
        assertThat(found.get().getRunAgentOwnerUserId()).isEqualTo(ownerAtTheRun);
        assertThat(found.get().getCurrentAgentOwnerUserId()).isEqualTo(ownerNow);
    }

    @Test
    void findRunOfPullRequest_repositorySpelledInAnotherCase_returnsTheRun() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        String repository = "Example/Repository-" + UUID.randomUUID();
        AgentRun buildRun = openedByBuildRun(organization, ticket, agent, agent, repository);

        // Act
        Optional<AgentRunOfPullRequestProjection> found = agentRunRepository.findRunOfPullRequest(organization,
                repository.toLowerCase(), NUMBER);

        // Assert
        assertThat(found).isPresent();
        assertThat(found.get().getRunId()).isEqualTo(buildRun.getId());
        assertThat(found.get().getCurrentAgentOwnerUserId()).isEqualTo(owner);
    }

    @Test
    void findRunOfPullRequest_noRunOpenedThePullRequest_returnsEmpty() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        String repository = repository();
        openedByBuildRun(organization, ticket, agent, agent, repository);

        // Act
        Optional<AgentRunOfPullRequestProjection> otherNumber = agentRunRepository.findRunOfPullRequest(organization,
                repository, NUMBER + 1);
        Optional<AgentRunOfPullRequestProjection> otherRepository = agentRunRepository.findRunOfPullRequest(
                organization, repository(), NUMBER);

        // Assert
        assertThat(otherNumber).isEmpty();
        assertThat(otherRepository).isEmpty();
    }

    @Test
    void findRunOfPullRequest_pullRequestWithTheSameNumberInAnotherOrganization_returnsOnlyTheOwnRun() {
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
        Optional<AgentRunOfPullRequestProjection> own = agentRunRepository.findRunOfPullRequest(organization,
                repository, NUMBER);
        Optional<AgentRunOfPullRequestProjection> other = agentRunRepository.findRunOfPullRequest(otherOrganization,
                otherRepository, NUMBER);
        Optional<AgentRunOfPullRequestProjection> ownAskedByOther = agentRunRepository.findRunOfPullRequest(
                otherOrganization, repository, NUMBER);
        Optional<AgentRunOfPullRequestProjection> otherAskedByOwn = agentRunRepository.findRunOfPullRequest(
                organization, otherRepository, NUMBER);

        // Assert
        assertThat(own).isPresent();
        assertThat(own.get().getRunId()).isEqualTo(ownRun.getId());
        assertThat(own.get().getCurrentAgentOwnerUserId()).isEqualTo(owner);
        assertThat(other).isPresent();
        assertThat(other.get().getRunId()).isEqualTo(otherRun.getId());
        assertThat(other.get().getCurrentAgentOwnerUserId()).isEqualTo(otherOwner);
        assertThat(ownAskedByOther).isEmpty();
        assertThat(otherAskedByOwn).isEmpty();
    }

    @Test
    void findRunOfPullRequest_ticketAndAgentDeletedSince_stillReturnsTheKeyAndTheOwner() {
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
        Optional<AgentRunOfPullRequestProjection> found = agentRunRepository.findRunOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        assertThat(found).isPresent();
        assertThat(found.get().getRunId()).isEqualTo(buildRun.getId());
        assertThat(found.get().getTicketKey()).isEqualTo(key);
        assertThat(found.get().getRunAgentOwnerUserId()).isEqualTo(owner);
        assertThat(found.get().getCurrentAgentOwnerUserId()).isEqualTo(owner);
    }

    @Test
    void findRunOfPullRequest_agentOwnerRemovedSince_returnsTheOwnerAtTheRunAndNoCurrentOwner() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        String repository = repository();
        AgentRun buildRun = openedByBuildRun(organization, ticket, agent, agent, repository);
        jdbc.update("UPDATE shrine.users SET agent_owner_user_id = NULL WHERE id = ?", agent);

        // Act
        Optional<AgentRunOfPullRequestProjection> found = agentRunRepository.findRunOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        assertThat(found).isPresent();
        assertThat(found.get().getRunId()).isEqualTo(buildRun.getId());
        assertThat(found.get().getRunAgentOwnerUserId()).isEqualTo(owner);
        assertThat(found.get().getCurrentAgentOwnerUserId()).isNull();
    }
}
