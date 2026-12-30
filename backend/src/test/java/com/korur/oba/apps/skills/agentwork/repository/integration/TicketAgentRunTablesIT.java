package com.korur.oba.apps.skills.agentwork.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.support.AgentPlanFixture;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the constraints of the agent work tables of Kazan against the Flyway-migrated PostgreSQL
 * schema: one active run per ticket and per duty, a duty on exactly the DUTY runs, one AGENT plan per
 * ticket with one agent row per version number, one open pull request per ticket, one row per pull
 * request whatever the case of its repository name, and the agent owner every run records. It also
 * proves the delete rules that keep plans and pull request links as an audit trail, and the lookup of
 * the run that opened a pull request, which the approval check needs to refuse the owner of that
 * run's agent.
 *
 * Each test creates its own organization, users, tickets and repository names with random ids and
 * removes them in the cleanup, so a database shared with a running backend is not disturbed.
 */
class TicketAgentRunTablesIT extends ObaIntegrationTest {

    /**
     * The run that opened pull request N of repository R, read in the organization that owns the
     * GitHub integration.
     */
    private static final String RUN_OF_PULL_REQUEST = """
            SELECT agent_run_id FROM skills.agent_pull_requests
            WHERE organization_id = ? AND repository_full_name = ? AND number = ?
            """;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> boardIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    /** The person every run of a test records as its agent's owner when it was created. */
    private UUID agentOwner;

    @BeforeEach
    void setUp() {
        agentOwner = user();
    }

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

    private UUID organization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, 'itest organization', 'ACTIVE'::shrine_organization_status_enum)", id);
        organizationIds.add(id);
        return id;
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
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

    private String repository() {
        return "example/" + UUID.randomUUID();
    }

    private UUID run(UUID organization, UUID ticket, UUID agent, String kind, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO skills.agent_runs (id, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     kind, state)
                VALUES (?, ?, ?, ?, ?, ?::skills_agent_run_kind_enum, ?::skills_agent_run_state_enum)
                """, id, organization, ticket, agent, agentOwner, kind, state);
        return id;
    }

    private UUID runOfPlan(UUID organization, UUID ticket, UUID agent, UUID plan, String kind, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO skills.agent_runs (id, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     plan_id, kind, state)
                VALUES (?, ?, ?, ?, ?, ?, ?::skills_agent_run_kind_enum, ?::skills_agent_run_state_enum)
                """, id, organization, ticket, agent, agentOwner, plan, kind, state);
        return id;
    }

    /** Stores a QUEUED run that names a duty, with a kind and ticket the database may refuse beside it. */
    private UUID runNamingDuty(UUID organization, UUID ticket, UUID duty, UUID agent, String kind) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO skills.agent_runs (id, organization_id, ticket_id, duty_id, agent_user_id,
                                                     agent_owner_user_id, kind)
                VALUES (?, ?, ?, ?, ?, ?, ?::skills_agent_run_kind_enum)
                """, id, organization, ticket, duty, agent, agentOwner, kind);
        return id;
    }

    /** Stores a QUEUED run that names the duty that started it, with a kind and ticket the database may refuse. */
    private UUID runStartedByDuty(UUID organization, UUID ticket, UUID startingDuty, UUID agent, String kind) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO skills.agent_runs (id, organization_id, ticket_id, started_by_duty_id, agent_user_id,
                                                     agent_owner_user_id, kind)
                VALUES (?, ?, ?, ?, ?, ?, ?::skills_agent_run_kind_enum)
                """, id, organization, ticket, startingDuty, agent, agentOwner, kind);
        return id;
    }

    /** Stores version 1 of the ticket's AGENT plan, approved by the agent's owner, and returns its agent data row. */
    private UUID plan(UUID organization, UUID ticket, UUID agent, UUID run) {
        return AgentPlanFixture.insertApproved(jdbc, organization, ticket, agent, run, "example/repository",
                "d".repeat(64), agentOwner);
    }

    private UUID skillsPlanOf(UUID agentPlanVersion) {
        return jdbc.queryForObject("SELECT plan_id FROM skills.agent_plan_versions WHERE id = ?", UUID.class,
                agentPlanVersion);
    }

    private UUID pullRequest(UUID organization, UUID ticket, UUID plan, UUID agentRun, String repository, int number,
                             String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO skills.agent_pull_requests (id, organization_id, ticket_id, plan_id, agent_run_id,
                                                              repository_full_name, number, url, head_branch, state)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'https://example.test/pull', 'branch', ?::skills_agent_pull_request_state_enum)
                """, id, organization, ticket, plan, agentRun, repository, number, state);
        return id;
    }

    private int rowsWithId(String table, UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM skills." + table + " WHERE id = ?", Integer.class, id);
    }

    private int agentWorkOf(UUID organization) {
        return jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM skills.agent_pull_requests WHERE organization_id = ?)
                     + (SELECT count(*) FROM skills.agent_plan_versions WHERE organization_id = ?)
                     + (SELECT count(*) FROM skills.plans WHERE organization_id = ?)
                     + (SELECT count(*) FROM skills.agent_runs WHERE organization_id = ?)
                """, Integer.class, organization, organization, organization, organization);
    }

    /**
     * A QUEUED PLAN run inserted without a fire count is stored with a fire count of 0, so the migrated tables accept
     * rows and fill in their defaults.
     */
    @Test
    void migration_applied_tablesAcceptRowsWithDefaults() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);

        UUID run = run(organization, ticket, agent, "PLAN", "QUEUED");

        assertEquals(0, jdbc.queryForObject("SELECT fire_count FROM skills.agent_runs WHERE id = ?", Integer.class, run));
    }

    /**
     * A second QUEUED run on a ticket that already has a QUEUED run is refused by the database, because at most one run
     * of a ticket is QUEUED or RUNNING, so a ticket never has two writers.
     */
    @Test
    void insertRun_secondQueuedRunOfTicket_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        run(organization, ticket, agent, "PLAN", "QUEUED");

        assertThrows(DataIntegrityViolationException.class, () -> run(organization, ticket, agent, "BUILD", "QUEUED"));
    }

    /**
     * A QUEUED run on a ticket whose earlier run is still RUNNING is refused by the database: a RUNNING run counts as
     * the ticket's one active run just like a QUEUED one.
     */
    @Test
    void insertRun_runningRunBesideQueuedRun_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        run(organization, ticket, agent, "PLAN", "RUNNING");

        assertThrows(DataIntegrityViolationException.class, () -> run(organization, ticket, agent, "BUILD", "QUEUED"));
    }

    /**
     * A ticket whose earlier runs ended as SUCCEEDED, FAILED and CANCELLED accepts a new QUEUED run, because only
     * QUEUED and RUNNING runs count as the ticket's active run.
     */
    @Test
    void insertRun_queuedRunAfterFinishedRun_isAllowed() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        run(organization, ticket, agent, "BUILD", "FAILED");
        run(organization, ticket, agent, "FIX", "CANCELLED");

        assertDoesNotThrow(() -> run(organization, ticket, agent, "BUILD", "QUEUED"));
    }

    /**
     * A QUEUED run on one ticket does not stop the same agent from getting a QUEUED run on another ticket: the one
     * active run holds per ticket, not per agent.
     */
    @Test
    void insertRun_queuedRunOnAnotherTicket_isAllowed() {
        UUID organization = organization();
        UUID agent = user();
        run(organization, ticket(organization, agent), agent, "PLAN", "QUEUED");

        assertDoesNotThrow(() -> run(organization, ticket(organization, agent), agent, "PLAN", "QUEUED"));
    }

    @ParameterizedTest
    @EnumSource(value = AgentRunState.class, names = {"QUEUED", "RUNNING"})
    @DisplayName("A second open run of a duty is refused, whether the first is QUEUED or RUNNING, "
            + "so two servers that start the same duty at once create one run")
    void secondOpenRunOfDuty_isRefused(AgentRunState openState) {
        // Arrange
        // A duty of an agent already has an open run.
        UUID organization = organization();
        UUID agent = user();
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, agentOwner);
        DutyFixture.insertRun(jdbc, organization, duty, agent, agentOwner, openState);

        // Act: a second run of the same duty is queued.
        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> DutyFixture.insertRun(jdbc, organization, duty, agent, agentOwner, AgentRunState.QUEUED));

        // Assert: the unique index on the open run of a duty refuses it.
        assertTrue(thrown.getMostSpecificCause().getMessage().contains("agent_runs_duty_id_active_uk"));
    }

    @ParameterizedTest
    @EnumSource(value = AgentRunState.class, mode = EnumSource.Mode.EXCLUDE, names = {"QUEUED", "RUNNING"})
    @DisplayName("A duty whose earlier run ended accepts a new QUEUED run, whatever the end state, "
            + "because only QUEUED and RUNNING runs count as its open run")
    void queuedRunAfterEndedRunOfDuty_isAllowed(AgentRunState endState) {
        // Arrange
        // The only run of a duty has ended.
        UUID organization = organization();
        UUID agent = user();
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, agentOwner);
        DutyFixture.insertRun(jdbc, organization, duty, agent, agentOwner, endState);

        // Act and Assert: a new run of the duty is queued without a refusal.
        assertDoesNotThrow(
                () -> DutyFixture.insertRun(jdbc, organization, duty, agent, agentOwner, AgentRunState.QUEUED));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("Two duties each have an open run at the same time, for two agents and for one agent alike, "
            + "because the one open run holds per duty, not per agent or organization")
    void openRunsOfTwoDuties_areAllowed(boolean sameAgent) {
        // Arrange
        // An organization has an agent, and a second one when the duties do not share an agent.
        UUID organization = organization();
        UUID firstAgent = user();
        UUID secondAgent = firstAgent;
        if (!sameAgent) {
            secondAgent = user();
        }
        // It has two duties, one for each agent or both for the same one.
        UUID firstDuty = DutyFixture.insertDuty(jdbc, organization, firstAgent, agentOwner);
        UUID secondDuty = DutyFixture.insertDuty(jdbc, organization, secondAgent, agentOwner);

        // Act: a run of each duty is queued.
        UUID firstRun = DutyFixture.insertRun(jdbc, organization, firstDuty, firstAgent, agentOwner,
                AgentRunState.QUEUED);
        UUID secondRun = DutyFixture.insertRun(jdbc, organization, secondDuty, secondAgent, agentOwner,
                AgentRunState.QUEUED);

        // Assert: both runs are stored.
        assertEquals(1, rowsWithId("agent_runs", firstRun));
        assertEquals(1, rowsWithId("agent_runs", secondRun));
    }

    @Test
    @DisplayName("A DUTY run that names no duty is refused, so every duty run says which duty it serves")
    void dutyRunWithoutDuty_isRefused() {
        // Arrange
        // An organization has an agent and no duty.
        UUID organization = organization();
        UUID agent = user();

        // Act: a DUTY run that names no duty is queued.
        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> run(organization, null, agent, "DUTY", "QUEUED"));

        // Assert: the check that ties the kind to the duty refuses it.
        assertTrue(thrown.getMostSpecificCause().getMessage().contains("agent_runs_kind_duty_id_ck"));
    }

    @Test
    @DisplayName("A PLAN run that names a duty is refused, so the kind alone tells whether a run serves a duty")
    void planRunWithDuty_isRefused() {
        // Arrange
        // An agent has a duty.
        UUID organization = organization();
        UUID agent = user();
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, agentOwner);

        // Act: a PLAN run that names the duty is queued.
        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> runNamingDuty(organization, null, duty, agent, "PLAN"));

        // Assert: the check that ties the kind to the duty refuses it.
        assertTrue(thrown.getMostSpecificCause().getMessage().contains("agent_runs_kind_duty_id_ck"));
    }

    @Test
    @DisplayName("A run that names both a duty and a ticket is refused, so a run works for one of them only")
    void runWithDutyAndTicket_isRefused() {
        // Arrange
        // An organization has a ticket and a duty.
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, agentOwner);

        // Act: a DUTY run that names both is queued.
        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> runNamingDuty(organization, ticket, duty, agent, "DUTY"));

        // Assert: the check that allows only one of the two refuses it.
        assertTrue(thrown.getMostSpecificCause().getMessage().contains("agent_runs_duty_id_ticket_id_ck"));
    }

    @Test
    @DisplayName("A PLAN run without a ticket is accepted, because a run outlives its ticket "
            + "and loses the ticket id when the ticket row is removed")
    void planRunWithoutTicket_isAllowed() {
        // Arrange
        // An organization has an agent and no ticket.
        UUID organization = organization();
        UUID agent = user();

        // Act and Assert: a PLAN run without a ticket is queued without a refusal.
        assertDoesNotThrow(() -> run(organization, null, agent, "PLAN", "QUEUED"));
    }

    @Test
    @DisplayName("A PLAN run of a ticket records the duty that started it")
    void planRunStartedByDuty_isStored() {
        // Arrange
        // An organization has a ticket and a duty.
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, agentOwner);

        // Act: a PLAN run of the ticket that the duty started is queued.
        UUID run = runStartedByDuty(organization, ticket, duty, agent, "PLAN");

        // Assert: the run holds the duty.
        assertEquals(duty, jdbc.queryForObject("SELECT started_by_duty_id FROM skills.agent_runs WHERE id = ?",
                UUID.class, run));
    }

    @ParameterizedTest
    @ValueSource(strings = {"BUILD", "FIX"})
    @DisplayName("A run of a ticket that is not a PLAN run cannot name a starting duty")
    void runOtherThanPlanStartedByDuty_isRefused(String kind) {
        // Arrange
        // An organization has a ticket and a duty.
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, agentOwner);

        // Act: a run of that kind that names the starting duty is queued.
        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> runStartedByDuty(organization, ticket, duty, agent, kind));

        // Assert: the check on the starting duty refuses it.
        assertTrue(thrown.getMostSpecificCause().getMessage()
                .contains("agent_runs_started_by_duty_id_plan_ticket_ck"));
    }

    @Test
    @DisplayName("A DUTY run cannot name a starting duty")
    void dutyRunStartedByDuty_isRefused() {
        // Arrange
        // An agent has a duty.
        UUID organization = organization();
        UUID agent = user();
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, agentOwner);

        // Act: a run of the duty is given that duty as its starting duty.
        UUID run = DutyFixture.insertRun(jdbc, organization, duty, agent, agentOwner, AgentRunState.QUEUED);
        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE skills.agent_runs SET started_by_duty_id = ? WHERE id = ?", duty, run));

        // Assert: the check on the starting duty refuses it.
        assertTrue(thrown.getMostSpecificCause().getMessage()
                .contains("agent_runs_started_by_duty_id_plan_ticket_ck"));
    }

    @Test
    @DisplayName("A PLAN run without a ticket cannot name a starting duty")
    void planRunWithoutTicketStartedByDuty_isRefused() {
        // Arrange
        // An agent has a duty.
        UUID organization = organization();
        UUID agent = user();
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, agentOwner);

        // Act: a PLAN run without a ticket that names the starting duty is queued.
        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> runStartedByDuty(organization, null, duty, agent, "PLAN"));

        // Assert: the check on the starting duty refuses it.
        assertTrue(thrown.getMostSpecificCause().getMessage()
                .contains("agent_runs_started_by_duty_id_plan_ticket_ck"));
    }

    @Test
    @DisplayName("A starting duty that does not exist is refused")
    void planRunStartedByUnknownDuty_isRefused() {
        // Arrange
        // An organization has a ticket and no duty.
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);

        // Act: a PLAN run that names an unknown starting duty is queued.
        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> runStartedByDuty(organization, ticket, UUID.randomUUID(), agent, "PLAN"));

        // Assert: the foreign key refuses it.
        assertTrue(thrown.getMostSpecificCause().getMessage().contains("agent_runs_started_by_duty_id_fk"));
    }

    /**
     * Storing a second AGENT plan for a ticket that already has one is refused by the unique index plans_ticket_id_uk,
     * because a ticket has one AGENT plan and every later proposal is a new version of it.
     */
    @Test
    void insertPlan_secondPlanOfTicket_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        plan(organization, ticket, agent, run);

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> plan(organization, ticket, agent, run));

        assertTrue(thrown.getMostSpecificCause().getMessage().contains("plans_ticket_id_uk"));
    }

    /**
     * Version 2 of a ticket's AGENT plan, with its agent data row, is stored beside version 1, so a later plan run adds
     * a version to the ticket's one plan.
     */
    @Test
    void insertPlanVersion_laterVersionOfTheTicketsPlan_isAllowed() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID skillsPlan = skillsPlanOf(plan(organization, ticket, agent, run));

        assertDoesNotThrow(() -> AgentPlanFixture.addVersion(jdbc, organization, ticket, agent, run, skillsPlan, 2,
                "example/repository", "d".repeat(64), null));
    }

    /**
     * A second agent data row that gives the ticket version number 1 again, here pointing at another Skills plan version,
     * is refused by the unique index agent_plan_versions_ticket_id_version_number_uk, so a version number names one
     * plan version of the ticket.
     */
    @Test
    void insertPlanVersion_sameVersionNumberOfTheTicketTwice_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID skillsPlan = skillsPlanOf(plan(organization, ticket, agent, run));
        UUID secondPlanVersion = jdbc.queryForObject("""
                INSERT INTO skills.plan_versions (plan_id, number, source, content, content_sha256, line_count,
                                                captured_at)
                VALUES (?, 2, 'AGENT_RUN'::plan_plan_version_source_enum, 'plan', ?, 1, now())
                RETURNING id
                """, UUID.class, skillsPlan, "a".repeat(64));

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("""
                        INSERT INTO skills.agent_plan_versions (organization_id, ticket_id, agent_user_id, run_id,
                                                              plan_id, plan_version_id, version_number,
                                                              repository_full_name, ticket_sha256)
                        VALUES (?, ?, ?, ?, ?, ?, 1, 'example/repository', ?)
                        """, organization, ticket, agent, run, skillsPlan, secondPlanVersion, "d".repeat(64)));

        assertTrue(thrown.getMostSpecificCause().getMessage()
                .contains("agent_plan_versions_ticket_id_version_number_uk"));
    }

    /**
     * A plan version stored without a ticket SHA-256 is refused by the database, so every plan version keeps the hash
     * of the ticket text that tells whether the ticket changed after the plan.
     */
    @Test
    void insertPlanVersion_withoutTicketSha256_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");

        assertThrows(DataIntegrityViolationException.class,
                () -> AgentPlanFixture.insert(jdbc, organization, ticket, agent, run, "example/repository", null,
                        AgentPlanFixture.Decision.NONE, null, null));
    }

    /**
     * A second OPEN pull request link on a ticket that already has an OPEN one is refused, even for another repository,
     * because a ticket has at most one OPEN pull request.
     */
    @Test
    void insertPullRequest_secondOpenPullRequestOfTicket_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun);
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "OPEN");

        assertThrows(DataIntegrityViolationException.class,
                () -> pullRequest(organization, ticket, plan, buildRun, repository(), 2, "OPEN"));
    }

    /**
     * A ticket whose earlier pull request is CLOSED accepts a new OPEN pull request, because only OPEN pull requests
     * count against the one per ticket.
     */
    @Test
    void insertPullRequest_openPullRequestAfterClosedOne_isAllowed() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun);
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "CLOSED");

        assertDoesNotThrow(() -> pullRequest(organization, ticket, plan, buildRun, repository(), 2, "OPEN"));
    }

    /**
     * Linking the same pull request, by repository and number, to a second ticket is refused, so each pull request has
     * one row and the lookup of the run that opened it finds one run.
     */
    @Test
    void insertPullRequest_sameRepositoryAndNumberOnAnotherTicket_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID firstTicket = ticket(organization, agent);
        UUID secondTicket = ticket(organization, agent);
        UUID firstPlanRun = run(organization, firstTicket, agent, "PLAN", "SUCCEEDED");
        UUID secondPlanRun = run(organization, secondTicket, agent, "PLAN", "SUCCEEDED");
        UUID firstPlan = plan(organization, firstTicket, agent, firstPlanRun);
        UUID secondPlan = plan(organization, secondTicket, agent, secondPlanRun);
        UUID firstBuildRun = runOfPlan(organization, firstTicket, agent, firstPlan, "BUILD", "SUCCEEDED");
        UUID secondBuildRun = runOfPlan(organization, secondTicket, agent, secondPlan, "BUILD", "SUCCEEDED");
        String repository = repository();
        pullRequest(organization, firstTicket, firstPlan, firstBuildRun, repository, 7, "OPEN");

        assertThrows(DataIntegrityViolationException.class,
                () -> pullRequest(organization, secondTicket, secondPlan, secondBuildRun, repository, 7, "OPEN"));
    }

    /**
     * Linking a pull request whose repository name differs only in case from an existing link with the same number is
     * refused by agent_pull_requests_repository_full_name_number_uk, and one row remains. GitHub compares repository
     * names ignoring case, so both spellings name the same pull request, and a second row would make the lookup of its
     * run find two.
     */
    @Test
    void insertPullRequest_sameNumberOfTheRepositorySpelledInAnotherCase_isRefusedByTheUniqueIndex() {
        UUID organization = organization();
        UUID agent = user();
        UUID firstTicket = ticket(organization, agent);
        UUID secondTicket = ticket(organization, agent);
        UUID firstPlanRun = run(organization, firstTicket, agent, "PLAN", "SUCCEEDED");
        UUID secondPlanRun = run(organization, secondTicket, agent, "PLAN", "SUCCEEDED");
        UUID firstPlan = plan(organization, firstTicket, agent, firstPlanRun);
        UUID secondPlan = plan(organization, secondTicket, agent, secondPlanRun);
        UUID firstBuildRun = runOfPlan(organization, firstTicket, agent, firstPlan, "BUILD", "SUCCEEDED");
        UUID secondBuildRun = runOfPlan(organization, secondTicket, agent, secondPlan, "BUILD", "SUCCEEDED");
        String repository = "Example/Repository-" + UUID.randomUUID();
        pullRequest(organization, firstTicket, firstPlan, firstBuildRun, repository, 7, "OPEN");

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> pullRequest(organization, secondTicket, secondPlan, secondBuildRun, repository.toLowerCase(), 7,
                        "OPEN"));

        assertTrue(thrown.getMostSpecificCause().getMessage()
                .contains("agent_pull_requests_repository_full_name_number_uk"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM skills.agent_pull_requests "
                + "WHERE lower(repository_full_name) = lower(?) AND number = 7", Integer.class, repository));
    }

    /**
     * A run inserted without the owner of its agent is refused, because the approval check refuses the person who owned
     * the agent when the run was created and needs that owner on every run.
     */
    @Test
    void insertRun_withoutAgentOwner_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO skills.agent_runs (organization_id, ticket_id, agent_user_id, kind)
                VALUES (?, ?, ?, 'PLAN'::skills_agent_run_kind_enum)
                """, organization, ticket, agent));
    }

    /**
     * A pull request link without the run that opened it is refused, because the approval check refuses the owner of
     * exactly that run's agent.
     */
    @Test
    void insertPullRequest_withoutAgentRun_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun);

        assertThrows(DataIntegrityViolationException.class,
                () -> pullRequest(organization, ticket, plan, null, repository(), 1, "OPEN"));
    }

    /**
     * Deleting the agent data row of the plan version that a pull request was built from is refused, so the pull
     * request link keeps the plan it was built from.
     */
    @Test
    void deletePlan_planWithPullRequestLink_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun);
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "MERGED");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM skills.agent_plan_versions WHERE id = ?", plan));
    }

    /**
     * Deleting the build run that opened a pull request is refused, so the link keeps the run that opened it and the
     * approval check can still find that run's agent owner.
     */
    @Test
    void deleteRun_runThatOpenedPullRequest_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun);
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "OPEN");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM skills.agent_runs WHERE id = ?", buildRun));
    }

    /**
     * Deleting an organization deletes all of its agent work: its pull request links, agent plan versions, plans and
     * runs.
     */
    @Test
    void deleteOrganization_organizationWithAgentWork_deletesAllAgentWork() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun);
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "OPEN");

        jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organization);

        assertEquals(0, agentWorkOf(organization));
    }

    @Test
    @DisplayName("Deleting an organization deletes its duty with the duty's run, "
            + "although a duty cannot be deleted while a run names it")
    void organizationWithDuty_deletesDutyAndRun() {
        // Arrange
        // An organization has a duty with a queued run.
        UUID organization = organization();
        UUID agent = user();
        UUID duty = DutyFixture.insertDuty(jdbc, organization, agent, agentOwner);
        UUID run = DutyFixture.insertRun(jdbc, organization, duty, agent, agentOwner, AgentRunState.QUEUED);

        // Act: the organization is deleted.
        jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organization);

        // Assert: the duty and its run are gone.
        assertEquals(0, rowsWithId("duties", duty));
        assertEquals(0, rowsWithId("agent_runs", run));
    }

    /**
     * When one agent planned and another agent built and opened the pull request, and the planner has a later FIX run
     * on the same plan, the lookup of the run of the pull request returns only the build run, whose agent is the
     * builder. The approval check therefore refuses the owner of the agent that opened the pull request, not one
     * inferred from the plan.
     */
    @Test
    void findRunOfPullRequest_buildRunOfAnotherAgentThanPlan_returnsBuildRun() {
        UUID organization = organization();
        UUID planner = user();
        UUID builder = user();
        UUID ticket = ticket(organization, planner);
        UUID planRun = run(organization, ticket, planner, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, planner, planRun);
        UUID buildRun = runOfPlan(organization, ticket, builder, plan, "BUILD", "SUCCEEDED");
        String repository = repository();
        pullRequest(organization, ticket, plan, buildRun, repository, 7, "OPEN");
        runOfPlan(organization, ticket, planner, plan, "FIX", "RUNNING");

        List<UUID> runs = jdbc.queryForList(RUN_OF_PULL_REQUEST, UUID.class, organization, repository, 7);

        assertEquals(List.of(buildRun), runs);
        assertEquals(builder, jdbc.queryForObject(
                "SELECT agent_user_id FROM skills.agent_runs WHERE id = ?", UUID.class, runs.get(0)));
    }

    /**
     * The lookup of the run of a pull request, read in another organization than the one that stored the link, returns
     * nothing, so an organization never finds another organization's agent run.
     */
    @Test
    void findRunOfPullRequest_otherOrganization_returnsNothing() {
        UUID organization = organization();
        UUID otherOrganization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun);
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        String repository = repository();
        pullRequest(organization, ticket, plan, buildRun, repository, 7, "OPEN");

        List<UUID> runs = jdbc.queryForList(RUN_OF_PULL_REQUEST, UUID.class, otherOrganization, repository, 7);

        assertTrue(runs.isEmpty());
    }
}
