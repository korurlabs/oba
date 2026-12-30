package com.korur.oba.apps.skills.agentwork.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.support.AgentPlanFixture;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestDeliveryRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the queries of the loop on agent pull requests and of the run sweep against the
 * Flyway-migrated PostgreSQL schema: the delivery records that make a redelivery a
 * no-op, the lookups of a pull request by number and by head, and the conditional updates a
 * sweep makes, which change a run only while it is still in the state the sweep read.
 *
 * Each test creates its own organization, users, tickets and repository names with random ids and
 * removes them in the cleanup. The sweep queries read every organization, so their results are
 * narrowed to the rows of the test.
 */
class AgentPullRequestLoopRepositoryIT extends ObaIntegrationTest {

    private static final int NUMBER = 7;
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private AgentRunRepository agentRunRepository;

    @Autowired
    private AgentPullRequestRepository agentPullRequestRepository;

    @Autowired
    private AgentPullRequestDeliveryRepository agentPullRequestDeliveryRepository;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> boardIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM skills.agent_pull_requests WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM skills.plans WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM skills.agent_runs WHERE organization_id = ?", id);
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

    // ── Deliveries ─────────────────────────────────────────────────────────

    /**
     * Recording the same GitHub delivery id twice, the second time under another event name, records it the first time
     * only: the first insert reports one row, the second reports none, and the table holds one row for that id, so a
     * redelivery is applied once.
     */
    @Test
    void insertDelivery_sameDeliveryIdTwice_storesOneRow() {
        // Arrange
        Fixture fixture = pullRequestFixture(repository());
        String deliveryId = UUID.randomUUID().toString();

        // Act
        int first = inTransaction(() -> agentPullRequestDeliveryRepository.insertIfAbsent(deliveryId, "pull_request",
                now(), fixture.organization(), fixture.pullRequest().getId()));
        int again = inTransaction(() -> agentPullRequestDeliveryRepository.insertIfAbsent(deliveryId, "workflow_run",
                now(), fixture.organization(), fixture.pullRequest().getId()));

        // Assert
        assertThat(first).isEqualTo(1);
        assertThat(again).isZero();
        assertThat(count("SELECT count(*) FROM skills.agent_pull_request_deliveries WHERE github_delivery_id = ?",
                deliveryId)).isEqualTo(1);
    }

    // ── Lookups of a pull request ──────────────────────────────────────────

    /**
     * A pull request is found by its repository spelled in upper case and its number within its own organization.
     * Another organization with the same repository and number finds nothing, and neither does another number.
     */
    @Test
    void findIdOf_repositoryInAnyCase_findsThePullRequestOfTheOrganizationOnly() {
        // Arrange
        String repository = repository();
        Fixture fixture = pullRequestFixture(repository);

        // Act and Assert
        assertThat(agentPullRequestRepository.findIdOf(fixture.organization(), repository.toUpperCase(), NUMBER))
                .contains(fixture.pullRequest().getId());
        assertThat(agentPullRequestRepository.findIdOf(organization(), repository, NUMBER)).isEmpty();
        assertThat(agentPullRequestRepository.findIdOf(fixture.organization(), repository, NUMBER + 1)).isEmpty();
    }

    /**
     * Looking up open pull requests by a head commit spelled in upper case finds only the open one on that commit and
     * skips a merged one on the same commit, and a commit no pull request is on finds nothing.
     */
    @Test
    void findIdsByHead_openPullRequestOnTheHead_findsItAndSkipsAnEndedOne() {
        // Arrange
        String repository = repository();
        Fixture open = pullRequestFixture(repository);
        setHead(open.pullRequest(), HEAD_SHA, AgentPullRequestState.OPEN);
        Fixture merged = pullRequestFixture(repository, open.organization(), NUMBER + 1);
        setHead(merged.pullRequest(), HEAD_SHA, AgentPullRequestState.MERGED);

        // Act
        List<UUID> found = agentPullRequestRepository.findIdsByHead(open.organization(), repository,
                HEAD_SHA.toUpperCase(), AgentPullRequestState.OPEN);

        // Assert
        assertThat(found).containsExactly(open.pullRequest().getId());
        assertThat(agentPullRequestRepository.findIdsByHead(open.organization(), repository,
                "f".repeat(40), AgentPullRequestState.OPEN)).isEmpty();
    }

    /**
     * A ticket's open pull request is found by the ticket and the OPEN state until the pull request is closed, after
     * which the lookup finds nothing.
     */
    @Test
    void findFirstByTicketIdAndState_openPullRequest_isFoundUntilItEnds() {
        // Arrange
        Fixture fixture = pullRequestFixture(repository());

        // Act and Assert
        assertThat(agentPullRequestRepository.findFirstByTicketIdAndState(fixture.ticket(), AgentPullRequestState.OPEN))
                .map(AgentPullRequest::getId).contains(fixture.pullRequest().getId());
        setHead(fixture.pullRequest(), HEAD_SHA, AgentPullRequestState.CLOSED);
        assertThat(agentPullRequestRepository.findFirstByTicketIdAndState(fixture.ticket(), AgentPullRequestState.OPEN))
                .isEmpty();
    }

    // ── Verdicts of the reviewer agent ─────────────────────────────────────

    /** The last request for changes is the one an approval must answer. */
    @Test
    @DisplayName("A request for changes writes its link and head on a row without a link, and a later one over them")
    void recordChangesRequest_noLinkOrAnotherOne_writesItsLinkAndHead() {
        // Arrange: an agent run's pull request has no verdict yet.
        String repository = repository();
        Fixture fixture = pullRequestFixture(repository);

        // Act and Assert: the first request for changes stores its link and head in the one row.
        assertThat(requestChanges(fixture, repository, HEAD_SHA, "first-link")).isEqualTo(1);
        assertThat(verdictOf(fixture)).containsEntry("changes_requested_url", "first-link")
                .containsEntry("reviewed_head_sha", HEAD_SHA);

        // Act and Assert: a later one on another head takes the place of the first.
        assertThat(requestChanges(fixture, repository, "f".repeat(40), "second-link")).isEqualTo(1);
        assertThat(verdictOf(fixture)).containsEntry("changes_requested_url", "second-link")
                .containsEntry("reviewed_head_sha", "f".repeat(40));
    }

    /** The approval did not answer a request for changes that crossed it. */
    @Test
    @DisplayName("An approval that read no link, or another one than the row holds, leaves the row's link and head")
    void recordReviewVerdict_outdatedEarlierLink_keepsTheLinkAndTheReviewedHead() {
        // Arrange: a request for changes stands on the pull request.
        String repository = repository();
        Fixture fixture = pullRequestFixture(repository);
        requestChanges(fixture, repository, HEAD_SHA, "current-link");

        // Act: two approvals of another head arrive, one that read no link and one that read an outdated link.
        int afterNone = approve(fixture, repository, "f".repeat(40), "");
        int afterAnother = approve(fixture, repository, "f".repeat(40), "outdated-link");

        // Assert: neither changed a row, and the request for changes and its head stand.
        assertThat(afterNone).isZero();
        assertThat(afterAnother).isZero();
        assertThat(verdictOf(fixture)).containsEntry("changes_requested_url", "current-link")
                .containsEntry("reviewed_head_sha", HEAD_SHA);
    }

    /** Nothing crossed the approval, so it answers the request for changes it read. */
    @Test
    @DisplayName("An approval that read what the row holds, no link or the current one, records its head and no link")
    void recordReviewVerdict_currentEarlierLink_recordsTheHeadAndClearsTheLink() {
        // Arrange: an agent run's pull request has no verdict yet.
        String repository = repository();
        Fixture fixture = pullRequestFixture(repository);

        // Act and Assert: an approval that read no link records its head and leaves no link.
        assertThat(approve(fixture, repository, HEAD_SHA, "")).isEqualTo(1);
        assertThat(verdictOf(fixture)).containsEntry("changes_requested_url", null)
                .containsEntry("reviewed_head_sha", HEAD_SHA);

        // Arrange: a request for changes follows.
        requestChanges(fixture, repository, HEAD_SHA, "current-link");

        // Act and Assert: an approval that read its link records the new head and clears the link.
        assertThat(approve(fixture, repository, "f".repeat(40), "current-link")).isEqualTo(1);
        assertThat(verdictOf(fixture)).containsEntry("changes_requested_url", null)
                .containsEntry("reviewed_head_sha", "f".repeat(40));
    }

    // ── Sweep reads and conditional updates ────────────────────────────────

    /**
     * Of three queued runs fired 30, 20 and 1 minute ago, the read with a 5-minute cutoff returns the two older ones,
     * oldest first, and leaves out the one fired a minute ago.
     */
    @Test
    void findStaleFires_queuedRunsFiredBeforeTheCutoff_oldestFirstAndNoFreshOne() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        Instant now = now();
        AgentRun older = firedRun(organization, ticket(organization, owner), agent, owner, now.minus(Duration.ofMinutes(30)));
        AgentRun newer = firedRun(organization, ticket(organization, owner), agent, owner, now.minus(Duration.ofMinutes(20)));
        AgentRun fresh = firedRun(organization, ticket(organization, owner), agent, owner, now.minus(Duration.ofMinutes(1)));

        // Act
        List<UUID> stale = idsOf(agentRunRepository.findAllByStateAndFiredAtBeforeOrderByFiredAtAsc(AgentRunState.QUEUED,
                now.minus(Duration.ofMinutes(5))), List.of(older.getId(), newer.getId(), fresh.getId()));

        // Assert
        assertThat(stale).containsExactly(older.getId(), newer.getId());
    }

    /**
     * The read of running runs with a deadline before now returns the run whose deadline passed a minute ago and skips
     * the one whose deadline is an hour away.
     */
    @Test
    void findOverdueRuns_runningRunsPastTheirDeadline_skipsOneStillInTime() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        Instant now = now();
        AgentRun overdue = runningRun(organization, ticket(organization, owner), agent, owner, now.minusSeconds(60));
        AgentRun inTime = runningRun(organization, ticket(organization, owner), agent, owner, now.plusSeconds(3600));

        // Act
        List<UUID> found = idsOf(agentRunRepository.findAllByStateAndDeadlineAtBefore(AgentRunState.RUNNING, now),
                List.of(overdue.getId(), inTime.getId()));

        // Assert
        assertThat(found).containsExactly(overdue.getId());
    }

    /**
     * Unfiring a fired run with the fire moment a sweep read changes it once: the first update clears the fire moment
     * and answer and takes the uncounted fire off the count, and a second sweep with the same read changes no row.
     */
    @Test
    void unfire_secondSweepWithTheSameRead_changesNothing() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        AgentRun run = firedRun(organization, ticket(organization, owner), agent(organization, owner), owner,
                now().minus(Duration.ofMinutes(20)));

        // Act
        int first = inTransaction(() -> agentRunRepository.unfire(run.getId(), AgentRunState.QUEUED, run.getFiredAt(),
                1, now()));
        int again = inTransaction(() -> agentRunRepository.unfire(run.getId(), AgentRunState.QUEUED, run.getFiredAt(),
                1, now()));

        // Assert
        assertThat(first).isEqualTo(1);
        assertThat(again).isZero();
        assertThat(jdbc.queryForMap("SELECT fired_at, fire_status, fire_count FROM skills.agent_runs WHERE id = ?",
                run.getId())).containsEntry("fired_at", null).containsEntry("fire_status", null)
                .containsEntry("fire_count", 0);
    }

    /**
     * A running run that one sweep timed out is not changed by a second sweep that tries to cancel it: the first end
     * changes one row, the second none, and the run stays TIMED_OUT.
     */
    @Test
    void end_secondSweepOnAnEndedRun_changesNothing() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        AgentRun run = runningRun(organization, ticket(organization, owner), agent(organization, owner), owner,
                now().minusSeconds(60));

        // Act
        int first = inTransaction(() -> agentRunRepository.end(run.getId(), AgentRunState.TIMED_OUT, "DEADLINE_PASSED",
                null, List.of(AgentRunState.QUEUED, AgentRunState.RUNNING), now()));
        int again = inTransaction(() -> agentRunRepository.end(run.getId(), AgentRunState.CANCELLED, "TICKET_DONE",
                null, List.of(AgentRunState.QUEUED, AgentRunState.RUNNING), now()));

        // Assert
        assertThat(first).isEqualTo(1);
        assertThat(again).isZero();
        assertThat(jdbc.queryForObject("SELECT state::text FROM skills.agent_runs WHERE id = ?", String.class,
                run.getId())).isEqualTo("TIMED_OUT");
    }

    /**
     * A queued build waiting for another ticket is found by that ticket, its wait ends on the first update only, the
     * second update changes no row, and afterwards no queued run waits for that ticket.
     */
    @Test
    void endWait_runWaitingForTheTicket_endsItsWaitOnce() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID blocking = ticket(organization, owner);
        AgentRun waiting = agentRunRepository.save(AgentRun.builder()
                .organizationId(organization)
                .ticketId(ticket(organization, owner))
                .agentUserId(agent)
                .agentOwnerUserId(owner)
                .kind(AgentRunKind.BUILD)
                .state(AgentRunState.QUEUED)
                .waitingForTicketId(blocking)
                .build());

        // Act
        List<AgentRun> found = agentRunRepository.findAllByWaitingForTicketIdAndState(blocking, AgentRunState.QUEUED);
        int first = inTransaction(() -> agentRunRepository.endWait(waiting.getId(), blocking, AgentRunState.QUEUED,
                now()));
        int again = inTransaction(() -> agentRunRepository.endWait(waiting.getId(), blocking, AgentRunState.QUEUED,
                now()));

        // Assert
        assertThat(found).extracting(AgentRun::getId).containsExactly(waiting.getId());
        assertThat(first).isEqualTo(1);
        assertThat(again).isZero();
        assertThat(agentRunRepository.findAllByWaitingForTicketIdAndState(blocking, AgentRunState.QUEUED)).isEmpty();
    }

    /**
     * A PLAN run created after a moment is found for its ticket and kind, in any state: a run of another kind
     * is not, and neither is the run when the moment lies after its creation. This is the check that keeps a
     * plan decision from queuing a second replan.
     */
    @Test
    void existsByTicketIdAndKindAndCreatedAtAfter_planRunSinceTheDecision_isFoundOnlyAfterIt() {
        // Arrange
        UUID organization = organization();
        UUID owner = human();
        UUID ticket = ticket(organization, owner);
        Instant before = now().minusSeconds(60);
        agentRunRepository.save(AgentRun.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent(organization, owner))
                .agentOwnerUserId(owner)
                .kind(AgentRunKind.PLAN)
                .state(AgentRunState.FAILED)
                .build());

        // Act and Assert
        assertThat(agentRunRepository.existsByTicketIdAndKindAndCreatedAtAfter(ticket, AgentRunKind.PLAN, before))
                .isTrue();
        assertThat(agentRunRepository.existsByTicketIdAndKindAndCreatedAtAfter(ticket, AgentRunKind.BUILD, before))
                .isFalse();
        assertThat(agentRunRepository.existsByTicketIdAndKindAndCreatedAtAfter(ticket, AgentRunKind.PLAN,
                now().plusSeconds(60))).isFalse();
    }

    // ── Fixtures ────────────────────────────────────────────────────────────

    /** An organization's ticket with a build run that opened pull request NUMBER of the repository. */
    private record Fixture(UUID organization, UUID ticket, AgentPullRequest pullRequest) {
    }

    private Fixture pullRequestFixture(String repository) {
        return pullRequestFixture(repository, organization(), NUMBER);
    }

    private Fixture pullRequestFixture(String repository, UUID organization, int number) {
        UUID owner = human();
        UUID agent = agent(organization, owner);
        UUID ticket = ticket(organization, owner);
        AgentRun planRun = run(organization, ticket, agent, owner, AgentRunKind.PLAN, null);
        UUID plan = AgentPlanFixture.insertApproved(jdbc, organization, ticket, agent, planRun.getId(), repository,
                "b".repeat(64), owner);
        AgentRun buildRun = run(organization, ticket, agent, owner, AgentRunKind.BUILD, plan);
        AgentPullRequest pullRequest = agentPullRequestRepository.save(AgentPullRequest.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .planId(plan)
                .agentRunId(buildRun.getId())
                .repositoryFullName(repository)
                .number(number)
                .url("https://github.com/" + repository + "/pull/" + number)
                .headBranch("claude/key-1")
                .build());
        return new Fixture(organization, ticket, pullRequest);
    }

    private AgentRun run(UUID organization, UUID ticket, UUID agent, UUID owner, AgentRunKind kind, UUID plan) {
        return agentRunRepository.save(AgentRun.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .agentOwnerUserId(owner)
                .planId(plan)
                .kind(kind)
                .state(AgentRunState.SUCCEEDED)
                .build());
    }

    private AgentRun firedRun(UUID organization, UUID ticket, UUID agent, UUID owner, Instant firedAt) {
        return agentRunRepository.save(AgentRun.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .agentOwnerUserId(owner)
                .kind(AgentRunKind.PLAN)
                .state(AgentRunState.QUEUED)
                .fireStatus(RoutineFireStatus.FIRED)
                .fireCount(1)
                .firedAt(firedAt)
                .build());
    }

    private AgentRun runningRun(UUID organization, UUID ticket, UUID agent, UUID owner, Instant deadlineAt) {
        return agentRunRepository.save(AgentRun.builder()
                .organizationId(organization)
                .ticketId(ticket)
                .agentUserId(agent)
                .agentOwnerUserId(owner)
                .kind(AgentRunKind.PLAN)
                .state(AgentRunState.RUNNING)
                .fireStatus(RoutineFireStatus.FIRED)
                .fireCount(1)
                .firedAt(deadlineAt.minus(Duration.ofHours(2)))
                .startedAt(deadlineAt.minus(Duration.ofHours(2)))
                .deadlineAt(deadlineAt)
                .build());
    }

    private void setHead(AgentPullRequest pullRequest, String headSha, AgentPullRequestState state) {
        jdbc.update("UPDATE skills.agent_pull_requests SET head_sha = ?, "
                + "state = ?::skills_agent_pull_request_state_enum WHERE id = ?", headSha, state.name(),
                pullRequest.getId());
    }

    private int requestChanges(Fixture fixture, String repository, String headSha, String link) {
        return inTransaction(() -> agentPullRequestRepository.recordChangesRequest(fixture.organization(), repository,
                NUMBER, headSha, link, now()));
    }

    private int approve(Fixture fixture, String repository, String headSha, String earlierLink) {
        return inTransaction(() -> agentPullRequestRepository.recordReviewVerdict(fixture.organization(), repository,
                NUMBER, headSha, earlierLink, now()));
    }

    private Map<String, Object> verdictOf(Fixture fixture) {
        return jdbc.queryForMap("SELECT reviewed_head_sha, changes_requested_url FROM skills.agent_pull_requests "
                + "WHERE id = ?", fixture.pullRequest().getId());
    }

    private UUID organization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, 'itest organization', "
                + "'ACTIVE'::shrine_organization_status_enum)", id);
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

    private UUID ticket(UUID organization, UUID creator) {
        UUID boardId = UUID.randomUUID();
        String prefix = "T" + boardId.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                boardId, "board " + prefix, prefix, "board-" + boardId, organization);
        boardIds.add(boardId);
        UUID ticketId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, key, type, mission_rank, board_id, created_by_id)
                VALUES (?, 'ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'M'::kazan_mission_rank_enum, ?, ?)
                """, ticketId, "KEY-" + ticketId, boardId, creator);
        return ticketId;
    }

    private <T> T inTransaction(Supplier<T> work) {
        return new TransactionTemplate(transactionManager).execute((TransactionStatus status) -> work.get());
    }

    private static List<UUID> idsOf(List<AgentRun> runs, List<UUID> ofTheTest) {
        return runs.stream().map(AgentRun::getId).filter(ofTheTest::contains).toList();
    }

    private static String repository() {
        return "example/" + UUID.randomUUID();
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
