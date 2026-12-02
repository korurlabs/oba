package com.korur.oba.apps.kaya.agentwork.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.support.AgentPlanFixture;
import com.korur.oba.apps.kaya.agentwork.support.AgentTicketFixture;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the constraints of the agent work tables of Kazan against the Flyway-migrated PostgreSQL
 * schema: one active run per ticket, one AGENT plan per ticket with one agent row per version number,
 * one open pull request per ticket, one row per pull request whatever the case of its repository name,
 * and the agent owner every run records. It also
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
            SELECT agent_run_id FROM kaya.agent_pull_requests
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
            jdbc.update("DELETE FROM kaya.agent_pull_requests WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM kaya.plans WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM kaya.agent_runs WHERE organization_id = ?", id);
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
        AgentTicketFixture.copyOf(jdbc, ticketId);
        return ticketId;
    }

    private String repository() {
        return "example/" + UUID.randomUUID();
    }

    private UUID run(UUID organization, UUID ticket, UUID agent, String kind, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kaya.agent_runs (id, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     kind, state)
                VALUES (?, ?, ?, ?, ?, ?::kaya_agent_run_kind_enum, ?::kaya_agent_run_state_enum)
                """, id, organization, ticket, agent, agentOwner, kind, state);
        return id;
    }

    private UUID runOfPlan(UUID organization, UUID ticket, UUID agent, UUID plan, String kind, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kaya.agent_runs (id, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     plan_id, kind, state)
                VALUES (?, ?, ?, ?, ?, ?, ?::kaya_agent_run_kind_enum, ?::kaya_agent_run_state_enum)
                """, id, organization, ticket, agent, agentOwner, plan, kind, state);
        return id;
    }

    /** Stores version 1 of the ticket's AGENT plan, approved by the agent's owner, and returns its agent data row. */
    private UUID plan(UUID organization, UUID ticket, UUID agent, UUID run) {
        return AgentPlanFixture.insertApproved(jdbc, organization, ticket, agent, run, "example/repository",
                "d".repeat(64), agentOwner);
    }

    private UUID kayaPlanOf(UUID agentPlanVersion) {
        return jdbc.queryForObject("SELECT plan_id FROM kaya.agent_plan_versions WHERE id = ?", UUID.class,
                agentPlanVersion);
    }

    private UUID pullRequest(UUID organization, UUID ticket, UUID plan, UUID agentRun, String repository, int number,
                             String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kaya.agent_pull_requests (id, organization_id, ticket_id, plan_id, agent_run_id,
                                                              repository_full_name, number, url, head_branch, state)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'https://example.test/pull', 'branch', ?::kaya_agent_pull_request_state_enum)
                """, id, organization, ticket, plan, agentRun, repository, number, state);
        return id;
    }

    private int rowsWithId(String table, UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM kaya." + table + " WHERE id = ?", Integer.class, id);
    }

    private int agentWorkOf(UUID organization) {
        return jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM kaya.agent_pull_requests WHERE organization_id = ?)
                     + (SELECT count(*) FROM kaya.agent_plan_versions WHERE organization_id = ?)
                     + (SELECT count(*) FROM kaya.plans WHERE organization_id = ?)
                     + (SELECT count(*) FROM kaya.agent_runs WHERE organization_id = ?)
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

        assertEquals(0, jdbc.queryForObject("SELECT fire_count FROM kaya.agent_runs WHERE id = ?", Integer.class, run));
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

    /**
     * Deleting Kaya's copy of a ticket keeps the ticket's CANCELLED run and clears the run's ticket id, so the run
     * outlives its deleted ticket as a record of what the agent did.
     */
    @Test
    void deleteTicket_runOfTicket_survivesWithoutTicket() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "CANCELLED");

        jdbc.update("DELETE FROM kaya.agent_tickets WHERE ticket_id = ?", ticket);

        assertNull(jdbc.queryForObject("SELECT ticket_id FROM kaya.agent_runs WHERE id = ?", UUID.class, run));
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
        UUID kayaPlan = kayaPlanOf(plan(organization, ticket, agent, run));

        assertDoesNotThrow(() -> AgentPlanFixture.addVersion(jdbc, organization, ticket, agent, run, kayaPlan, 2,
                "example/repository", "d".repeat(64), null));
    }

    /**
     * A second agent data row that gives the ticket version number 1 again, here pointing at another Kaya plan version,
     * is refused by the unique index agent_plan_versions_ticket_id_version_number_uk, so a version number names one
     * plan version of the ticket.
     */
    @Test
    void insertPlanVersion_sameVersionNumberOfTheTicketTwice_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID kayaPlan = kayaPlanOf(plan(organization, ticket, agent, run));
        UUID secondPlanVersion = jdbc.queryForObject("""
                INSERT INTO kaya.plan_versions (plan_id, number, source, content, content_sha256, line_count,
                                                captured_at)
                VALUES (?, 2, 'AGENT_RUN'::plan_plan_version_source_enum, 'plan', ?, 1, now())
                RETURNING id
                """, UUID.class, kayaPlan, "a".repeat(64));

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("""
                        INSERT INTO kaya.agent_plan_versions (organization_id, ticket_id, agent_user_id, run_id,
                                                              plan_id, plan_version_id, version_number,
                                                              repository_full_name, ticket_sha256)
                        VALUES (?, ?, ?, ?, ?, ?, 1, 'example/repository', ?)
                        """, organization, ticket, agent, run, kayaPlan, secondPlanVersion, "d".repeat(64)));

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
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM kaya.agent_pull_requests "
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
                INSERT INTO kaya.agent_runs (organization_id, ticket_id, agent_user_id, kind)
                VALUES (?, ?, ?, 'PLAN'::kaya_agent_run_kind_enum)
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
     * Deleting Kaya's copy of a ticket that has an AGENT plan is refused and the plan stays, because a plan with its
     * decision is the audit trail of what an agent was allowed to build.
     */
    @Test
    void deleteTicket_ticketWithPlan_isRefusedAndKeepsPlan() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID kayaPlan = kayaPlanOf(plan(organization, ticket, agent, run));

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM kaya.agent_tickets WHERE ticket_id = ?", ticket));
        assertEquals(1, rowsWithId("plans", kayaPlan));
    }

    /**
     * Deleting Kaya's copy of a ticket that a pull request link names is refused and the link stays, also when the plan
     * belongs to another ticket, because the link is the audit trail of what an agent opened.
     */
    @Test
    void deleteTicket_ticketWithPullRequestLink_isRefusedAndKeepsLink() {
        UUID organization = organization();
        UUID agent = user();
        // The plan sits on another ticket, so only the pull request link can refuse the delete.
        UUID planTicket = ticket(organization, agent);
        UUID pullRequestTicket = ticket(organization, agent);
        UUID planRun = run(organization, planTicket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, planTicket, agent, planRun);
        UUID buildRun = runOfPlan(organization, planTicket, agent, plan, "BUILD", "SUCCEEDED");
        UUID pullRequest = pullRequest(organization, pullRequestTicket, plan, buildRun, repository(), 1, "MERGED");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM kaya.agent_tickets WHERE ticket_id = ?", pullRequestTicket));
        assertEquals(1, rowsWithId("agent_pull_requests", pullRequest));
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
                () -> jdbc.update("DELETE FROM kaya.agent_plan_versions WHERE id = ?", plan));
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
                () -> jdbc.update("DELETE FROM kaya.agent_runs WHERE id = ?", buildRun));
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
                "SELECT agent_user_id FROM kaya.agent_runs WHERE id = ?", UUID.class, runs.get(0)));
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
