package com.korur.oba.apps.kazan.agentrun.repository.integration;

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
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the constraints of the agent work tables of Kazan against the Flyway-migrated PostgreSQL
 * schema: one active run per ticket, one approved plan per ticket, one open pull request per ticket,
 * one row per pull request whatever the case of its repository name, one row per workflow version,
 * one active version per workflow, and the agent owner every run records. It also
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
            SELECT agent_run_id FROM kazan.ticket_agent_pull_requests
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
                INSERT INTO kazan.ticket_agent_runs (id, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     kind, state)
                VALUES (?, ?, ?, ?, ?, ?::kazan_ticket_agent_run_kind_enum, ?::kazan_ticket_agent_run_state_enum)
                """, id, organization, ticket, agent, agentOwner, kind, state);
        return id;
    }

    private UUID runOfPlan(UUID organization, UUID ticket, UUID agent, UUID plan, String kind, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_runs (id, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     plan_id, kind, state)
                VALUES (?, ?, ?, ?, ?, ?, ?::kazan_ticket_agent_run_kind_enum, ?::kazan_ticket_agent_run_state_enum)
                """, id, organization, ticket, agent, agentOwner, plan, kind, state);
        return id;
    }

    private UUID plan(UUID organization, UUID ticket, UUID agent, UUID run, int version, String state) {
        return plan(organization, ticket, agent, run, version, state, "d".repeat(64));
    }

    private UUID plan(UUID organization, UUID ticket, UUID agent, UUID run, int version, String state, String ticketSha256) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_plans (id, organization_id, ticket_id, agent_user_id, run_id, version_number,
                                                      repository_full_name, content, content_sha256, ticket_sha256, state)
                VALUES (?, ?, ?, ?, ?, ?, 'example/repository', 'plan', ?, ?, ?::kazan_ticket_agent_plan_state_enum)
                """, id, organization, ticket, agent, run, version, "a".repeat(64), ticketSha256, state);
        return id;
    }

    private UUID pullRequest(UUID organization, UUID ticket, UUID plan, UUID agentRun, String repository, int number,
                             String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_pull_requests (id, organization_id, ticket_id, plan_id, agent_run_id,
                                                              repository_full_name, number, url, head_branch, state)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'https://example.test/pull', 'branch', ?::kazan_ticket_agent_pull_request_state_enum)
                """, id, organization, ticket, plan, agentRun, repository, number, state);
        return id;
    }

    private UUID workflowVersion(UUID organization, UUID publisher, String name, int version, boolean active) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.agent_workflow_versions (id, organization_id, published_by_user_id, name, version_number,
                                                           content, content_sha256, source_commit, published_at, active)
                VALUES (?, ?, ?, ?, ?, 'workflow', ?, ?, CURRENT_TIMESTAMP, ?)
                """, id, organization, publisher, name, version, "b".repeat(64), "c".repeat(40), active);
        return id;
    }

    private int rowsWithId(String table, UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM kazan." + table + " WHERE id = ?", Integer.class, id);
    }

    private int agentWorkOf(UUID organization) {
        return jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM kazan.ticket_agent_pull_requests WHERE organization_id = ?)
                     + (SELECT count(*) FROM kazan.ticket_agent_plans WHERE organization_id = ?)
                     + (SELECT count(*) FROM kazan.ticket_agent_runs WHERE organization_id = ?)
                     + (SELECT count(*) FROM kazan.agent_workflow_versions WHERE organization_id = ?)
                """, Integer.class, organization, organization, organization, organization);
    }

    @Test
    void migration_applied_tablesAcceptRowsWithDefaults() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);

        UUID run = run(organization, ticket, agent, "PLAN", "QUEUED");

        assertEquals(0, jdbc.queryForObject("SELECT fire_count FROM kazan.ticket_agent_runs WHERE id = ?", Integer.class, run));
    }

    @Test
    void insertRun_secondQueuedRunOfTicket_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        run(organization, ticket, agent, "PLAN", "QUEUED");

        assertThrows(DataIntegrityViolationException.class, () -> run(organization, ticket, agent, "BUILD", "QUEUED"));
    }

    @Test
    void insertRun_runningRunBesideQueuedRun_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        run(organization, ticket, agent, "PLAN", "RUNNING");

        assertThrows(DataIntegrityViolationException.class, () -> run(organization, ticket, agent, "BUILD", "QUEUED"));
    }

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

    @Test
    void insertRun_queuedRunOnAnotherTicket_isAllowed() {
        UUID organization = organization();
        UUID agent = user();
        run(organization, ticket(organization, agent), agent, "PLAN", "QUEUED");

        assertDoesNotThrow(() -> run(organization, ticket(organization, agent), agent, "PLAN", "QUEUED"));
    }

    @Test
    void deleteTicket_runOfTicket_survivesWithoutTicket() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "CANCELLED");

        jdbc.update("DELETE FROM kazan.tickets WHERE id = ?", ticket);

        assertNull(jdbc.queryForObject("SELECT ticket_id FROM kazan.ticket_agent_runs WHERE id = ?", UUID.class, run));
    }

    @Test
    void insertPlan_secondApprovedPlanOfTicket_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        plan(organization, ticket, agent, run, 1, "APPROVED");

        assertThrows(DataIntegrityViolationException.class, () -> plan(organization, ticket, agent, run, 2, "APPROVED"));
    }

    @Test
    void insertPlan_approvedPlanBesideRejectedAndSupersededPlans_isAllowed() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        plan(organization, ticket, agent, run, 1, "REJECTED");
        plan(organization, ticket, agent, run, 2, "SUPERSEDED");

        assertDoesNotThrow(() -> plan(organization, ticket, agent, run, 3, "APPROVED"));
    }

    @Test
    void insertPlan_sameVersionNumberTwice_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        plan(organization, ticket, agent, run, 1, "PROPOSED");

        assertThrows(DataIntegrityViolationException.class, () -> plan(organization, ticket, agent, run, 1, "PROPOSED"));
    }

    @Test
    void insertPlan_withoutTicketSha256_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");

        assertThrows(DataIntegrityViolationException.class,
                () -> plan(organization, ticket, agent, run, 1, "PROPOSED", null));
    }

    @Test
    void insertPullRequest_secondOpenPullRequestOfTicket_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun, 1, "APPROVED");
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "OPEN");

        assertThrows(DataIntegrityViolationException.class,
                () -> pullRequest(organization, ticket, plan, buildRun, repository(), 2, "OPEN"));
    }

    @Test
    void insertPullRequest_openPullRequestAfterClosedOne_isAllowed() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun, 1, "APPROVED");
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "CLOSED");

        assertDoesNotThrow(() -> pullRequest(organization, ticket, plan, buildRun, repository(), 2, "OPEN"));
    }

    @Test
    void insertPullRequest_sameRepositoryAndNumberOnAnotherTicket_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID firstTicket = ticket(organization, agent);
        UUID secondTicket = ticket(organization, agent);
        UUID firstPlanRun = run(organization, firstTicket, agent, "PLAN", "SUCCEEDED");
        UUID secondPlanRun = run(organization, secondTicket, agent, "PLAN", "SUCCEEDED");
        UUID firstPlan = plan(organization, firstTicket, agent, firstPlanRun, 1, "APPROVED");
        UUID secondPlan = plan(organization, secondTicket, agent, secondPlanRun, 1, "APPROVED");
        UUID firstBuildRun = runOfPlan(organization, firstTicket, agent, firstPlan, "BUILD", "SUCCEEDED");
        UUID secondBuildRun = runOfPlan(organization, secondTicket, agent, secondPlan, "BUILD", "SUCCEEDED");
        String repository = repository();
        pullRequest(organization, firstTicket, firstPlan, firstBuildRun, repository, 7, "OPEN");

        assertThrows(DataIntegrityViolationException.class,
                () -> pullRequest(organization, secondTicket, secondPlan, secondBuildRun, repository, 7, "OPEN"));
    }

    @Test
    void insertPullRequest_sameNumberOfTheRepositorySpelledInAnotherCase_isRefusedByTheUniqueIndex() {
        UUID organization = organization();
        UUID agent = user();
        UUID firstTicket = ticket(organization, agent);
        UUID secondTicket = ticket(organization, agent);
        UUID firstPlanRun = run(organization, firstTicket, agent, "PLAN", "SUCCEEDED");
        UUID secondPlanRun = run(organization, secondTicket, agent, "PLAN", "SUCCEEDED");
        UUID firstPlan = plan(organization, firstTicket, agent, firstPlanRun, 1, "APPROVED");
        UUID secondPlan = plan(organization, secondTicket, agent, secondPlanRun, 1, "APPROVED");
        UUID firstBuildRun = runOfPlan(organization, firstTicket, agent, firstPlan, "BUILD", "SUCCEEDED");
        UUID secondBuildRun = runOfPlan(organization, secondTicket, agent, secondPlan, "BUILD", "SUCCEEDED");
        String repository = "Example/Repository-" + UUID.randomUUID();
        pullRequest(organization, firstTicket, firstPlan, firstBuildRun, repository, 7, "OPEN");

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> pullRequest(organization, secondTicket, secondPlan, secondBuildRun, repository.toLowerCase(), 7,
                        "OPEN"));

        assertTrue(thrown.getMostSpecificCause().getMessage()
                .contains("ticket_agent_pull_requests_repository_full_name_number_uk"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM kazan.ticket_agent_pull_requests "
                + "WHERE lower(repository_full_name) = lower(?) AND number = 7", Integer.class, repository));
    }

    @Test
    void insertRun_withoutAgentOwner_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO kazan.ticket_agent_runs (organization_id, ticket_id, agent_user_id, kind)
                VALUES (?, ?, ?, 'PLAN'::kazan_ticket_agent_run_kind_enum)
                """, organization, ticket, agent));
    }

    @Test
    void insertPullRequest_withoutAgentRun_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun, 1, "APPROVED");

        assertThrows(DataIntegrityViolationException.class,
                () -> pullRequest(organization, ticket, plan, null, repository(), 1, "OPEN"));
    }

    @Test
    void deleteTicket_ticketWithPlan_isRefusedAndKeepsPlan() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, run, 1, "REJECTED");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM kazan.tickets WHERE id = ?", ticket));
        assertEquals(1, rowsWithId("ticket_agent_plans", plan));
    }

    @Test
    void deleteTicket_ticketWithPullRequestLink_isRefusedAndKeepsLink() {
        UUID organization = organization();
        UUID agent = user();
        // The plan sits on another ticket, so only the pull request link can refuse the delete.
        UUID planTicket = ticket(organization, agent);
        UUID pullRequestTicket = ticket(organization, agent);
        UUID planRun = run(organization, planTicket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, planTicket, agent, planRun, 1, "APPROVED");
        UUID buildRun = runOfPlan(organization, planTicket, agent, plan, "BUILD", "SUCCEEDED");
        UUID pullRequest = pullRequest(organization, pullRequestTicket, plan, buildRun, repository(), 1, "MERGED");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM kazan.tickets WHERE id = ?", pullRequestTicket));
        assertEquals(1, rowsWithId("ticket_agent_pull_requests", pullRequest));
    }

    @Test
    void deletePlan_planWithPullRequestLink_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun, 1, "APPROVED");
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "MERGED");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM kazan.ticket_agent_plans WHERE id = ?", plan));
    }

    @Test
    void deleteRun_runThatOpenedPullRequest_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun, 1, "APPROVED");
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "OPEN");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM kazan.ticket_agent_runs WHERE id = ?", buildRun));
    }

    @Test
    void deleteOrganization_organizationWithAgentWork_deletesAllAgentWork() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID version = workflowVersion(organization, agent, "agent-run-build", 1, true);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun, 1, "APPROVED");
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        jdbc.update("UPDATE kazan.ticket_agent_runs SET workflow_version_id = ? WHERE id = ?", version, buildRun);
        pullRequest(organization, ticket, plan, buildRun, repository(), 1, "OPEN");

        jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organization);

        assertEquals(0, agentWorkOf(organization));
    }

    @Test
    void findRunOfPullRequest_buildRunOfAnotherAgentThanPlan_returnsBuildRun() {
        UUID organization = organization();
        UUID planner = user();
        UUID builder = user();
        UUID ticket = ticket(organization, planner);
        UUID planRun = run(organization, ticket, planner, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, planner, planRun, 1, "APPROVED");
        UUID buildRun = runOfPlan(organization, ticket, builder, plan, "BUILD", "SUCCEEDED");
        String repository = repository();
        pullRequest(organization, ticket, plan, buildRun, repository, 7, "OPEN");
        runOfPlan(organization, ticket, planner, plan, "FIX", "RUNNING");

        List<UUID> runs = jdbc.queryForList(RUN_OF_PULL_REQUEST, UUID.class, organization, repository, 7);

        assertEquals(List.of(buildRun), runs);
        assertEquals(builder, jdbc.queryForObject(
                "SELECT agent_user_id FROM kazan.ticket_agent_runs WHERE id = ?", UUID.class, runs.get(0)));
    }

    @Test
    void findRunOfPullRequest_otherOrganization_returnsNothing() {
        UUID organization = organization();
        UUID otherOrganization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID planRun = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, planRun, 1, "APPROVED");
        UUID buildRun = runOfPlan(organization, ticket, agent, plan, "BUILD", "SUCCEEDED");
        String repository = repository();
        pullRequest(organization, ticket, plan, buildRun, repository, 7, "OPEN");

        List<UUID> runs = jdbc.queryForList(RUN_OF_PULL_REQUEST, UUID.class, otherOrganization, repository, 7);

        assertTrue(runs.isEmpty());
    }

    @Test
    void insertWorkflowVersion_secondActiveVersionOfWorkflow_isRefused() {
        UUID organization = organization();
        UUID publisher = user();
        workflowVersion(organization, publisher, "agent-run-plan", 1, true);

        assertThrows(DataIntegrityViolationException.class,
                () -> workflowVersion(organization, publisher, "agent-run-plan", 2, true));
    }

    @Test
    void insertWorkflowVersion_sameVersionNumberTwice_isRefused() {
        UUID organization = organization();
        UUID publisher = user();
        workflowVersion(organization, publisher, "agent-run-plan", 1, false);

        assertThrows(DataIntegrityViolationException.class,
                () -> workflowVersion(organization, publisher, "agent-run-plan", 1, false));
    }

    @Test
    void insertWorkflowVersion_inactiveVersionAndOtherWorkflowAndOtherOrganization_areAllowed() {
        UUID organization = organization();
        UUID otherOrganization = organization();
        UUID publisher = user();
        workflowVersion(organization, publisher, "agent-run-plan", 1, true);

        assertDoesNotThrow(() -> {
            workflowVersion(organization, publisher, "agent-run-plan", 2, false);
            workflowVersion(organization, publisher, "agent-run-build", 1, true);
            workflowVersion(otherOrganization, publisher, "agent-run-plan", 1, true);
        });
    }

    @Test
    void insertWorkflowVersion_unknownWorkflowName_isRefused() {
        UUID organization = organization();
        UUID publisher = user();

        assertThrows(DataIntegrityViolationException.class,
                () -> workflowVersion(organization, publisher, "agent-run-other", 1, false));
    }
}
