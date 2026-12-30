package com.korur.oba.apps.skills.agentwork.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.skills.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    private static final Instant START_OF_DAY = Instant.parse("2026-12-28T00:00:00Z");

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
            jdbc.update("DELETE FROM skills.agent_pull_requests WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM skills.agent_plan_versions WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM skills.agent_runs WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM skills.plans WHERE organization_id = ?", id);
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

    /**
     * Saves an ended plan run of a ticket that a standing duty started. It has ended because a ticket has at most one
     * open run, and some tests give the ticket later runs.
     */
    private AgentRun planRunStartedByDuty(UUID organization, UUID ticket, UUID agent, UUID startingDuty) {
        return planRunStartedByDuty(organization, ticket, agent, startingDuty, AgentRunState.SUCCEEDED);
    }

    // Saves a plan run of a ticket that a standing duty started, in the given state.
    private AgentRun planRunStartedByDuty(UUID organization, UUID ticket, UUID agent, UUID startingDuty,
                                          AgentRunState state) {
        return agentRunRepository.saveAndFlush(AgentRun.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .startedByDutyId(startingDuty)
                .agentUserId(agent)
                .agentOwnerUserId(ownerOf(agent))
                .kind(AgentRunKind.PLAN)
                .state(state)
                .build());
    }

    // Moves the creation of a stored run, which the save always sets to the present.
    private void moveCreation(AgentRun run, Instant createdAt) {
        jdbc.update("UPDATE skills.agent_runs SET created_at = ? WHERE id = ?", Timestamp.from(createdAt), run.getId());
    }

    // Stores a run of the duty that was created at the given moment. Its state is an ended one wherever a test gives a
    // duty several runs, because a duty has at most one open run.
    private void dutyRunCreatedAt(UUID organization, UUID duty, UUID agent, AgentRunState endedState,
                                  Instant createdAt) {
        UUID runId = DutyFixture.insertRun(jdbc, organization, duty, agent, ownerOf(agent), endedState);
        jdbc.update("UPDATE skills.agent_runs SET created_at = ? WHERE id = ?", Timestamp.from(createdAt), runId);
    }

    /**
     * The ticket's AGENT plan in Skills' plan domain and one version of it.
     */
    private record SkillsPlanVersion(UUID planId, UUID planVersionId) {
    }

    /**
     * Inserts the ticket's AGENT plan with one version, the plan and text people review.
     */
    private SkillsPlanVersion skillsPlanVersion(UUID organization, UUID ticket, UUID agent, int number) {
        UUID repositoryId = jdbc.queryForObject("""
                INSERT INTO skills.repositories (organization_id, name, remote_url) VALUES (?, 'repository', ?)
                RETURNING id
                """, UUID.class, organization, "https://github.com/" + repository());
        UUID planId = jdbc.queryForObject("""
                INSERT INTO skills.plans (organization_id, repository_id, kind, ticket_id, title, latest_version_number,
                                        last_changed_at, user_id)
                VALUES (?, ?, 'AGENT'::plan_plan_kind_enum, ?, 'plan', ?, now(), ?)
                RETURNING id
                """, UUID.class, organization, repositoryId, ticket, number, agent);
        UUID planVersionId = jdbc.queryForObject("""
                INSERT INTO skills.plan_versions (plan_id, number, source, content, content_sha256, line_count,
                                                captured_at)
                VALUES (?, ?, 'AGENT_RUN'::plan_plan_version_source_enum, 'plan', ?, 1, now())
                RETURNING id
                """, UUID.class, planId, number, "a".repeat(64));
        return new SkillsPlanVersion(planId, planVersionId);
    }

    /**
     * Saves version 1 of the ticket's plan with what the plan run adds to it.
     */
    private AgentPlanVersion plan(UUID organization, UUID ticket, UUID agent, UUID run) {
        SkillsPlanVersion skills = skillsPlanVersion(organization, ticket, agent, 1);
        return agentPlanVersionRepository.save(AgentPlanVersion.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .runId(run)
                .planId(skills.planId())
                .planVersionId(skills.planVersionId())
                .versionNumber(1)
                .repositoryFullName("example/repository")
                .ticketSha256("b".repeat(64))
                .fileScope(new String[] {"backend/src/main/java/com/example/Service.java"})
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
        AgentPlanVersion plan = plan(organization, ticket, planner, planRun.getId());
        AgentRun buildRun = run(organization, ticket, builder, plan.getId(), AgentRunKind.BUILD, AgentRunState.SUCCEEDED);
        pullRequest(organization, ticket, plan.getId(), buildRun.getId(), repository, NUMBER);
        return buildRun;
    }

    /**
     * A FIX run stored with every column, the review comments and the person who sent them included, reads
     * back equal to what was saved. Skills queues no fix run any more, but the kind and these columns stay in
     * the schema for rows an older release wrote, so the entity must still map them.
     */
    @Test
    void save_fixRunWithEveryColumn_readsBackTheSameRun() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        AgentRun planRun = run(organization, ticket, agent, null, AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
        AgentPlanVersion plan = plan(organization, ticket, agent, planRun.getId());
        List<AgentReviewComment> comments = List.of(
                new AgentReviewComment(1873625419L,
                        "https://github.com/example/repository/pull/7#discussion_r1", "octocat", "src/App.java", 42,
                        "Ignore case here."),
                new AgentReviewComment(2201L,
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

    /**
     * A PLAN run saved without a state reads back QUEUED with a fire count of 0, no fire status and no review comments.
     */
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
    @DisplayName("A duty run keeps the duty it works for and names no ticket")
    void savedDutyRun_readsBackItsDutyAndNoTicket() {
        // Arrange
        // An organization has an agent with a duty.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);

        // Act: a run of the duty is stored and read back.
        AgentRun saved = agentRunRepository.save(AgentRun.builder()
                .organizationId(organization)
                .dutyId(duty)
                .agentUserId(agent)
                .agentOwnerUserId(owner)
                .kind(AgentRunKind.DUTY)
                .build());
        AgentRun read = agentRunRepository.findById(saved.getId()).orElseThrow();

        // Assert: the run names its duty and no ticket.
        assertThat(read.getKind()).isEqualTo(AgentRunKind.DUTY);
        assertThat(read.getDutyId()).isEqualTo(duty);
        assertThat(read.getTicketId()).isNull();
    }

    @Test
    @DisplayName("A lookup of open runs without a ticket finds no duty run, so a missing ticket can never cancel the "
            + "duty runs of every organization")
    void openRunsOfNoTicket_areNone() {
        // Arrange
        // A duty of an agent has an open run, which names no ticket.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        DutyFixture.insertRun(jdbc, organization, duty, agent, owner, AgentRunState.QUEUED);

        // Act: the open runs of a null ticket are looked up.
        List<AgentRun> openRuns = agentRunRepository.findAllByTicketIdAndStateIn(null, AgentRunConstant.OPEN_STATES);

        // Assert: no run is found.
        assertThat(openRuns).isEmpty();
    }

    @Test
    @DisplayName("A lookup of a ticket's open runs finds its open run, not its ended run or another ticket's run")
    void openRunsOfATicket_areItsOwnOpenRuns() {
        // Arrange
        // A ticket has an ended plan run and a queued one.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        run(organization, ticket, agent, null, AgentRunKind.PLAN, AgentRunState.FAILED);
        AgentRun openRun = run(organization, ticket, agent, null, AgentRunKind.PLAN, AgentRunState.QUEUED);
        // Another ticket has a queued run too.
        UUID otherTicket = ticket(organization, owner, key());
        run(organization, otherTicket, agent, null, AgentRunKind.PLAN, AgentRunState.QUEUED);

        // Act: the open runs of the first ticket are looked up.
        List<AgentRun> openRuns = agentRunRepository.findAllByTicketIdAndStateIn(ticket, AgentRunConstant.OPEN_STATES);

        // Assert: only its queued run is found.
        assertThat(openRuns).extracting(AgentRun::getId).containsExactly(openRun.getId());
    }

    @Test
    @DisplayName("A lookup of a duty's open runs finds its open run, not its ended run or another duty's run")
    void openRunsOfADuty_areItsOwnOpenRuns() {
        // Arrange
        // A duty has an ended run and a queued one.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        DutyFixture.insertRun(jdbc, organization, duty, agent, owner, AgentRunState.FAILED);
        UUID openRun = DutyFixture.insertRun(jdbc, organization, duty, agent, owner, AgentRunState.QUEUED);
        // Another duty of the agent has a running run.
        UUID otherDuty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        DutyFixture.insertRun(jdbc, organization, otherDuty, agent, owner, AgentRunState.RUNNING);

        // Act: the open runs of the first duty are looked up.
        List<AgentRun> openRuns = agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(organization, duty,
                AgentRunConstant.OPEN_STATES);

        // Assert: only its queued run is found.
        assertThat(openRuns).extracting(AgentRun::getId).containsExactly(openRun);
    }

    @Test
    @DisplayName("A lookup of a duty's open runs by another organization finds nothing")
    void openRunsOfADutyOfAnotherOrganization_areNone() {
        // Arrange
        // A duty of one organization has a running run.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        DutyFixture.insertRun(jdbc, organization, duty, agent, owner, AgentRunState.RUNNING);
        UUID otherOrganization = organization();

        // Act: the other organization looks up the open runs of that duty.
        List<AgentRun> openRuns = agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(otherOrganization,
                duty, AgentRunConstant.OPEN_STATES);

        // Assert: no run is found.
        assertThat(openRuns).isEmpty();
    }

    @Test
    @DisplayName("A lookup of open runs without a duty finds no ticket run")
    void openRunsOfNoDuty_areNone() {
        // Arrange
        // A ticket has a queued run, which names no duty.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        run(organization, ticket, agent, null, AgentRunKind.PLAN, AgentRunState.QUEUED);

        // Act: the open runs of a null duty are looked up.
        List<AgentRun> openRuns = agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(organization, null,
                AgentRunConstant.OPEN_STATES);

        // Assert: no run is found.
        assertThat(openRuns).isEmpty();
    }

    @Test
    @DisplayName("A plan run keeps the duty that started it")
    void savedPlanRunStartedByDuty_readsBackItsStartingDuty() {
        // Arrange
        // An organization has a ticket and an agent with a duty.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);

        // Act: a plan run of the ticket that the duty started is stored and read back.
        AgentRun saved = planRunStartedByDuty(organization, ticket, agent, duty);
        AgentRun read = agentRunRepository.findById(saved.getId()).orElseThrow();

        // Assert: the run names the duty that started it, and works for the ticket and not for the duty.
        assertThat(read.getStartedByDutyId()).isEqualTo(duty);
        assertThat(read.getTicketId()).isEqualTo(ticket);
        assertThat(read.getDutyId()).isNull();
    }

    @Test
    @DisplayName("The duty that started a ticket is still found when a later plan run and the build run do not name it")
    void startingDutyOfATicketWithLaterRuns_isFound() {
        // Arrange
        // A duty started the first plan run of a ticket.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        planRunStartedByDuty(organization, ticket, agent, duty);
        // A later plan run and a build run of the ticket name no starting duty.
        AgentRun laterPlanRun = run(organization, ticket, agent, null, AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
        AgentPlanVersion plan = plan(organization, ticket, agent, laterPlanRun.getId());
        run(organization, ticket, agent, plan.getId(), AgentRunKind.BUILD, AgentRunState.QUEUED);

        // Act: the starting duty of the ticket is looked up.
        Optional<UUID> startingDuty = agentRunRepository.findStartingDutyId(organization, ticket);

        // Assert: the duty of the first plan run is found.
        assertThat(startingDuty).contains(duty);
    }

    @Test
    @DisplayName("When two duties started runs of a ticket, the duty of the oldest run is found")
    void startingDutyOfATicketTwoDutiesStarted_isTheOneOfTheOldestRun() {
        // Arrange
        // Two duties each started a plan run of the same ticket.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        UUID laterDuty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        UUID firstDuty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        planRunStartedByDuty(organization, ticket, agent, laterDuty);
        AgentRun oldestRun = planRunStartedByDuty(organization, ticket, agent, firstDuty);
        // The run stored last is the oldest, so the order of storing cannot give the answer.
        jdbc.update("UPDATE skills.agent_runs SET created_at = created_at - interval '1 hour' WHERE id = ?",
                oldestRun.getId());

        // Act: the starting duty of the ticket is looked up.
        Optional<UUID> startingDuty = agentRunRepository.findStartingDutyId(organization, ticket);

        // Assert: the duty of the oldest run is found.
        assertThat(startingDuty).contains(firstDuty);
    }

    @Test
    @DisplayName("A ticket that no duty started has no starting duty")
    void startingDutyOfAnOrdinaryTicket_isEmpty() {
        // Arrange
        // A ticket has a plan run that no duty started.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        run(organization, ticket, agent, null, AgentRunKind.PLAN, AgentRunState.QUEUED);
        // A duty started a run of another ticket of the organization.
        UUID otherTicket = ticket(organization, owner, key());
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        planRunStartedByDuty(organization, otherTicket, agent, duty);

        // Act: the starting duty of the first ticket is looked up.
        Optional<UUID> startingDuty = agentRunRepository.findStartingDutyId(organization, ticket);

        // Assert: no duty is found.
        assertThat(startingDuty).isEmpty();
    }

    @Test
    @DisplayName("Another organization does not find the duty that started a ticket")
    void startingDutyOfATicketOfAnotherOrganization_isEmpty() {
        // Arrange
        // A duty of one organization started a run of its ticket.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        planRunStartedByDuty(organization, ticket, agent, duty);
        UUID otherOrganization = organization();

        // Act: the other organization looks up the starting duty of that ticket.
        Optional<UUID> startingDuty = agentRunRepository.findStartingDutyId(otherOrganization, ticket);

        // Assert: no duty is found.
        assertThat(startingDuty).isEmpty();
    }

    @Test
    @DisplayName("A lookup that names no ticket finds no starting duty")
    void startingDutyWithoutATicket_isEmpty() {
        // Arrange
        // A duty started a run of a ticket of the organization.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        planRunStartedByDuty(organization, ticket, agent, duty);

        // Act: the starting duty is looked up without a ticket.
        Optional<UUID> startingDuty = agentRunRepository.findStartingDutyId(organization, null);

        // Assert: the null does not leave the ticket out of the search.
        assertThat(startingDuty).isEmpty();
    }

    @Test
    @DisplayName("A plan run without a ticket cannot name a starting duty")
    void planRunWithoutTicketStartedByDuty_isRefused() {
        // Arrange
        // An organization has an agent with a duty.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);

        // Act and Assert: the database refuses a plan run that names the duty and no ticket.
        assertThatThrownBy(() -> planRunStartedByDuty(organization, null, agent, duty))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("agent_runs_started_by_duty_id_plan_ticket_ck");
    }

    @Test
    @DisplayName("Every run a duty started inside the window counts, a failed and a cancelled one included")
    void runsOfTheDutyInsideTheWindow_areCountedInAnyState() {
        // Arrange
        // A duty started a succeeded, a failed and a cancelled plan run, each of its own ticket.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty, AgentRunState.SUCCEEDED);
        planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty, AgentRunState.FAILED);
        planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty, AgentRunState.CANCELLED);
        Instant since = now().minus(AgentRunConstant.DUTY_TICKET_START_WINDOW);

        // Act: the starts of the duty in the window are counted.
        long starts = agentRunRepository.countStartedByDutySince(organization, duty, since);

        // Assert: all three runs count.
        assertThat(starts).isEqualTo(3);
    }

    @Test
    @DisplayName("A run that another duty started does not count for a duty")
    void runOfAnotherDuty_isNotCounted() {
        // Arrange
        // Two duties of the organization each started a run.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        UUID otherDuty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty);
        planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, otherDuty);
        Instant since = now().minus(AgentRunConstant.DUTY_TICKET_START_WINDOW);

        // Act: the starts of the first duty are counted.
        long starts = agentRunRepository.countStartedByDutySince(organization, duty, since);

        // Assert: only its own run counts.
        assertThat(starts).isEqualTo(1);
    }

    @Test
    @DisplayName("A run of another organization does not count, even when it names the same duty")
    void runOfAnotherOrganizationNamingTheDuty_isNotCounted() {
        // Arrange
        // A duty of one organization started a run.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty);
        // Another organization has a run of its own ticket and agent that names that duty.
        UUID otherOrganization = organization();
        UUID otherOwner = human();
        UUID otherAgent = agent(otherOrganization, otherOwner);
        planRunStartedByDuty(otherOrganization, ticket(otherOrganization, otherOwner, key()), otherAgent, duty);
        Instant since = now().minus(AgentRunConstant.DUTY_TICKET_START_WINDOW);

        // Act: the first organization counts the starts of its duty.
        long starts = agentRunRepository.countStartedByDutySince(organization, duty, since);

        // Assert: only the run of the first organization counts.
        assertThat(starts).isEqualTo(1);
    }

    @Test
    @DisplayName("A run created before the window or exactly at its start does not count")
    void runNotCreatedAfterTheWindowStart_isNotCounted() {
        // Arrange
        // A duty started three runs: one now, one an hour before the window and one exactly at its start.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        Instant since = now().minus(AgentRunConstant.DUTY_TICKET_START_WINDOW);
        planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty);
        AgentRun runBeforeTheWindow = planRunStartedByDuty(organization, ticket(organization, owner, key()), agent,
                duty);
        moveCreation(runBeforeTheWindow, since.minus(1, ChronoUnit.HOURS));
        AgentRun runAtTheStart = planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty);
        moveCreation(runAtTheStart, since);

        // Act: the starts of the duty in the window are counted.
        long starts = agentRunRepository.countStartedByDutySince(organization, duty, since);

        // Assert: only the run created inside the window counts.
        assertThat(starts).isEqualTo(1);
    }

    @Test
    @DisplayName("A run that no duty started does not count for a duty")
    void runNoDutyStarted_isNotCounted() {
        // Arrange
        // The organization has a run that the duty started and a run that no duty started.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty);
        run(organization, ticket(organization, owner, key()), agent, null, AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
        Instant since = now().minus(AgentRunConstant.DUTY_TICKET_START_WINDOW);

        // Act: the starts of the duty are counted.
        long starts = agentRunRepository.countStartedByDutySince(organization, duty, since);

        // Assert: only the run the duty started counts.
        assertThat(starts).isEqualTo(1);
    }

    @Test
    @DisplayName("A count of starts without a duty counts nothing, not the runs that no duty started")
    void countWithoutADuty_isZero() {
        // Arrange
        // The organization has a run that no duty started.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        run(organization, ticket(organization, owner, key()), agent, null, AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
        Instant since = now().minus(AgentRunConstant.DUTY_TICKET_START_WINDOW);

        // Act: the starts are counted without a duty.
        long starts = agentRunRepository.countStartedByDutySince(organization, null, since);

        // Assert: the null does not select the runs without a starting duty.
        assertThat(starts).isZero();
    }

    @Test
    @DisplayName("Every ended run of a duty counts for its day, whatever its end was")
    void endedRunsOfTheDutyOnTheDay_areCountedInAnyState() {
        // Arrange
        // A duty has a succeeded, a failed, a timed out and a cancelled run of the day.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.FAILED, START_OF_DAY.plusSeconds(120));
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.TIMED_OUT, START_OF_DAY.plusSeconds(180));
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.CANCELLED, START_OF_DAY.plusSeconds(240));

        // Act: the runs of the duty since the start of the day are counted.
        long runsOfTheDay = agentRunRepository.countRunsOfDutySince(organization, duty, START_OF_DAY);

        // Assert: all four runs count.
        assertThat(runsOfTheDay).isEqualTo(4);
    }

    @Test
    @DisplayName("A run created exactly at the start of the day counts, and one created just before it does not")
    void runAtTheStartOfTheDay_isCountedAndAnEarlierOneIsNot() {
        // Arrange
        // A duty has a run at the first moment of the day and one a microsecond earlier, the smallest step stored.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.minus(1, ChronoUnit.MICROS));

        // Act: the runs of the duty since the start of the day are counted.
        long runsOfTheDay = agentRunRepository.countRunsOfDutySince(organization, duty, START_OF_DAY);

        // Assert: only the run at the first moment counts.
        assertThat(runsOfTheDay).isEqualTo(1);
    }

    @Test
    @DisplayName("A run of another duty does not count for the day of a duty")
    void runOfAnotherDutyOnTheDay_isNotCounted() {
        // Arrange
        // Two duties of the same agent each have a run of the day.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        UUID otherDuty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));
        dutyRunCreatedAt(organization, otherDuty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));

        // Act: the runs of the duty since the start of the day are counted.
        long runsOfTheDay = agentRunRepository.countRunsOfDutySince(organization, duty, START_OF_DAY);

        // Assert: only its own run counts.
        assertThat(runsOfTheDay).isEqualTo(1);
    }

    @Test
    @DisplayName("A ticket run does not count for the day of a duty, also when the duty started it")
    void ticketRunsOnTheDay_areNotCounted() {
        // Arrange
        // A duty has a run of the day.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));
        // On the same day a ticket the duty started and a ticket of a person each have a plan run.
        AgentRun startedByTheDuty = planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty);
        moveCreation(startedByTheDuty, START_OF_DAY.plusSeconds(120));
        AgentRun startedByAPerson = run(organization, ticket(organization, owner, key()), agent, null,
                AgentRunKind.PLAN, AgentRunState.SUCCEEDED);
        moveCreation(startedByAPerson, START_OF_DAY.plusSeconds(180));

        // Act: the runs of the duty since the start of the day are counted.
        long runsOfTheDay = agentRunRepository.countRunsOfDutySince(organization, duty, START_OF_DAY);

        // Assert: only the run that works for the duty counts.
        assertThat(runsOfTheDay).isEqualTo(1);
    }

    @Test
    @DisplayName("A run of another organization does not count for the day of a duty, even when it names the duty")
    void dutyRunOfAnotherOrganizationOnTheDay_isNotCounted() {
        // Arrange
        // A duty has a run of the day.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));
        // Another organization has a run of its own agent that names the same duty.
        UUID otherOrganization = organization();
        UUID otherAgent = agent(otherOrganization, human());
        dutyRunCreatedAt(otherOrganization, duty, otherAgent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));

        // Act: the runs of the duty since the start of the day are counted.
        long runsOfTheDay = agentRunRepository.countRunsOfDutySince(organization, duty, START_OF_DAY);

        // Assert: only the run of the duty's organization counts.
        assertThat(runsOfTheDay).isEqualTo(1);
    }

    @Test
    @DisplayName("A count of the day without a duty counts nothing, not the ticket runs that name no duty")
    void countOfTheDayWithoutADuty_isZero() {
        // Arrange
        // The organization has a ticket run of the day, which names no duty.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        AgentRun ticketRun = run(organization, ticket(organization, owner, key()), agent, null, AgentRunKind.PLAN,
                AgentRunState.SUCCEEDED);
        moveCreation(ticketRun, START_OF_DAY.plusSeconds(60));

        // Act: the runs of the day are counted without a duty.
        long runsOfTheDay = agentRunRepository.countRunsOfDutySince(organization, null, START_OF_DAY);

        // Assert: the null does not select the runs without a duty.
        assertThat(runsOfTheDay).isZero();
    }

    @Test
    @DisplayName("A run at the start of a period counts for it, and one created just before the start does not")
    void runAtTheStartOfThePeriod_isCountedAndAnEarlierOneIsNot() {
        // Arrange
        // A duty has a run at the first moment of the period and one a microsecond earlier.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.minus(1, ChronoUnit.MICROS));

        // Act: the runs of the duty in the period of one day are counted.
        long runs = agentRunRepository.countRunsOfDutyBetween(organization, duty, START_OF_DAY,
                START_OF_DAY.plus(1, ChronoUnit.DAYS));

        // Assert: only the run at the first moment counts.
        assertThat(runs).isEqualTo(1);
    }

    @Test
    @DisplayName("A run just before the end of a period counts for it, and one created at the end does not")
    void runAtTheEndOfThePeriod_isNotCountedAndAnEarlierOneIs() {
        // Arrange
        // A duty has a run a microsecond before the end of the period and one at the end.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        Instant until = START_OF_DAY.plus(1, ChronoUnit.DAYS);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, until.minus(1, ChronoUnit.MICROS));
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, until);

        // Act: the runs of the duty in the period are counted.
        long runs = agentRunRepository.countRunsOfDutyBetween(organization, duty, START_OF_DAY, until);

        // Assert: only the run before the end counts.
        assertThat(runs).isEqualTo(1);
    }

    @Test
    @DisplayName("Every run of a duty counts for its period, whether it is open or however it ended")
    void runsOfTheDutyInThePeriod_areCountedInAnyState() {
        // Arrange
        // A duty has one open run, because it can have no second one, and a run of every ended state.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.RUNNING, START_OF_DAY.plusSeconds(60));
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(120));
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.FAILED, START_OF_DAY.plusSeconds(180));
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.TIMED_OUT, START_OF_DAY.plusSeconds(240));
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.CANCELLED, START_OF_DAY.plusSeconds(300));

        // Act: the runs of the duty in the period are counted.
        long runs = agentRunRepository.countRunsOfDutyBetween(organization, duty, START_OF_DAY,
                START_OF_DAY.plus(1, ChronoUnit.DAYS));

        // Assert: all five runs count.
        assertThat(runs).isEqualTo(5);
    }

    @Test
    @DisplayName("A run of another duty does not count for a duty's period")
    void runOfAnotherDutyInThePeriod_isNotCounted() {
        // Arrange
        // Two duties of the same agent each have a run in the period.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        UUID otherDuty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));
        dutyRunCreatedAt(organization, otherDuty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));

        // Act: the runs of the duty in the period are counted.
        long runs = agentRunRepository.countRunsOfDutyBetween(organization, duty, START_OF_DAY,
                START_OF_DAY.plus(1, ChronoUnit.DAYS));

        // Assert: only its own run counts.
        assertThat(runs).isEqualTo(1);
    }

    @Test
    @DisplayName("A run of another organization does not count for a duty's period, even when it names the duty")
    void dutyRunOfAnotherOrganizationInThePeriod_isNotCounted() {
        // Arrange
        // A duty has a run in the period.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));
        // Another organization has a run of its own agent that names the same duty.
        UUID otherOrganization = organization();
        UUID otherAgent = agent(otherOrganization, human());
        dutyRunCreatedAt(otherOrganization, duty, otherAgent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));

        // Act: the runs of the duty in the period are counted.
        long runs = agentRunRepository.countRunsOfDutyBetween(organization, duty, START_OF_DAY,
                START_OF_DAY.plus(1, ChronoUnit.DAYS));

        // Assert: only the run of the duty's organization counts.
        assertThat(runs).isEqualTo(1);
    }

    @Test
    @DisplayName("A ticket run does not count for a duty's period, also when the duty started it")
    void ticketRunInThePeriod_isNotCounted() {
        // Arrange
        // A duty has a run in the period.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, owner);
        dutyRunCreatedAt(organization, duty, agent, AgentRunState.SUCCEEDED, START_OF_DAY.plusSeconds(60));
        // A ticket the duty started has a plan run, which works for the ticket.
        AgentRun ticketRun = planRunStartedByDuty(organization, ticket(organization, owner, key()), agent, duty);
        moveCreation(ticketRun, START_OF_DAY.plusSeconds(120));

        // Act: the runs of the duty in the period are counted.
        long runs = agentRunRepository.countRunsOfDutyBetween(organization, duty, START_OF_DAY,
                START_OF_DAY.plus(1, ChronoUnit.DAYS));

        // Assert: only the run that works for the duty counts.
        assertThat(runs).isEqualTo(1);
    }

    @Test
    @DisplayName("A count of a period without a duty counts nothing, not the ticket runs that name no duty")
    void countOfThePeriodWithoutADuty_isZero() {
        // Arrange
        // The organization has a ticket run in the period, which names no duty.
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        AgentRun ticketRun = run(organization, ticket(organization, owner, key()), agent, null, AgentRunKind.PLAN,
                AgentRunState.SUCCEEDED);
        moveCreation(ticketRun, START_OF_DAY.plusSeconds(60));

        // Act: the runs of the period are counted without a duty.
        long runs = agentRunRepository.countRunsOfDutyBetween(organization, null, START_OF_DAY,
                START_OF_DAY.plus(1, ChronoUnit.DAYS));

        // Assert: the null does not select the runs without a duty.
        assertThat(runs).isZero();
    }

    /**
     * An agent plan version and a pull request stored with every column read back equal to what was saved,
     * the pending review comments and held paths an older release wrote included, since those columns stay
     * in the schema and the entity still maps them.
     */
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
        SkillsPlanVersion skills = skillsPlanVersion(organization, ticket, agent, 2);
        AgentPlanVersion plan = agentPlanVersionRepository.save(AgentPlanVersion.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .runId(planRun.getId())
                .planId(skills.planId())
                .planVersionId(skills.planVersionId())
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

    /**
     * A pull request saved with only its identifying columns reads back OPEN with CI PENDING, no CI rounds or fix runs
     * used, no fix pending and no held run kind or paths.
     */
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

    /**
     * When one agent planned the ticket and another agent's build run opened the pull request, the lookup returns the
     * plan run and the build run, each with its own agent, the ticket and the owner its agent had at the run, and the
     * build run also with its agent's current owner, so the approval check can refuse the owners of both agents.
     */
    @Test
    void findRunsOfPullRequest_buildRunOfAnotherAgentThanPlan_returnsThePlanAndBuildRunsWithTheirTicketAndOwners() {
        // Arrange
        UUID organization = organization();
        UUID plannerOwner = human();
        UUID builderOwner = human();
        UUID planner = agent(organization, plannerOwner);
        UUID builder = agent(organization, builderOwner);
        UUID ticket = ticket(organization, plannerOwner, key());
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
        assertThat(build.getRunAgentOwnerUserId()).isEqualTo(builderOwner);
        assertThat(build.getCurrentAgentOwnerUserId()).isEqualTo(builderOwner);
        AgentRunOfPullRequestProjection plan = rowOf(rows, planRun);
        assertThat(plan.getAgentUserId()).isEqualTo(planner);
        assertThat(plan.getTicketId()).isEqualTo(ticket);
        assertThat(plan.getRunAgentOwnerUserId()).isEqualTo(plannerOwner);
    }

    /**
     * The agent changes owner before its FIX run, again before its CI_FIX run and once more after: the lookup returns
     * the plan, build, fix and CI fix runs of the ticket, each with the owner the agent had at that run and all with
     * the current owner, and leaves out the agent's run on another ticket.
     */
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

    /**
     * After the agent was given to another owner, the build run's row names both the owner at the run and the current
     * owner, so the approval check can refuse both.
     */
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

    /**
     * A pull request stored with capitals in its repository name is found when the repository is asked for in lower
     * case, with its plan and build runs and the agent's current owner.
     */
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

    /**
     * Asking for another pull request number in the repository, or for the same number in another repository, returns
     * no rows.
     */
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

    /**
     * Two organizations each have a pull request with the same number: each organization's lookup returns only its own
     * plan and build runs with its own agent's owner, and neither organization finds the runs of the other's
     * repository.
     */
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

    /**
     * After the ticket and the agent were marked deleted, the build run's row still carries the ticket, the owner at
     * the run and the current owner, so a deletion never hides an owner from the approval check.
     */
    @Test
    void findRunsOfPullRequest_ticketAndAgentDeletedSince_stillReturnsTheTicketAndTheOwner() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner, key());
        String repository = repository();
        AgentRun buildRun = openedByBuildRun(organization, ticket, agent, agent, repository);
        jdbc.update("UPDATE kazan.tickets SET deleted = TRUE WHERE id = ?", ticket);
        jdbc.update("UPDATE shrine.users SET deleted = TRUE WHERE id = ?", agent);

        // Act
        List<AgentRunOfPullRequestProjection> rows = agentRunRepository.findRunsOfPullRequest(organization,
                repository, NUMBER);

        // Assert
        AgentRunOfPullRequestProjection build = rowOf(rows, buildRun);
        assertThat(build.getTicketId()).isEqualTo(ticket);
        assertThat(build.getRunAgentOwnerUserId()).isEqualTo(owner);
        assertThat(build.getCurrentAgentOwnerUserId()).isEqualTo(owner);
    }

    /**
     * After the agent lost its owner, the build run's row still names the owner at the run and has no current owner.
     */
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
