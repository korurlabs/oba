package com.korur.oba.apps.kazan.agentrun.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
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

/**
 * Runs the partial unique indexes of the agent work tables of Kazan against the Flyway-migrated
 * PostgreSQL schema: one active run per ticket, one approved plan per ticket, one open pull request
 * per ticket and one active version per workflow.
 *
 * Each test creates its own organization, users and tickets with random ids and removes them in the
 * cleanup, so a database shared with a running backend is not disturbed.
 */
class TicketAgentRunTablesIT extends ObaIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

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

    private UUID run(UUID organization, UUID ticket, UUID agent, String kind, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_runs (id, organization_id, ticket_id, agent_user_id, kind, state)
                VALUES (?, ?, ?, ?, ?::kazan_ticket_agent_run_kind_enum, ?::kazan_ticket_agent_run_state_enum)
                """, id, organization, ticket, agent, kind, state);
        return id;
    }

    private UUID plan(UUID organization, UUID ticket, UUID agent, UUID run, int version, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_plans (id, organization_id, ticket_id, agent_user_id, run_id, version_number,
                                                      repository_full_name, content, content_sha256, state)
                VALUES (?, ?, ?, ?, ?, ?, 'example/repository', 'plan', ?, ?::kazan_ticket_agent_plan_state_enum)
                """, id, organization, ticket, agent, run, version, "a".repeat(64), state);
        return id;
    }

    private UUID pullRequest(UUID organization, UUID ticket, UUID plan, int number, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_pull_requests (id, organization_id, ticket_id, plan_id, repository_full_name,
                                                              number, url, head_branch, state)
                VALUES (?, ?, ?, ?, ?, ?, 'https://example.test/pull', 'branch', ?::kazan_ticket_agent_pull_request_state_enum)
                """, id, organization, ticket, plan, "example/" + id, number, state);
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
    void insertPullRequest_secondOpenPullRequestOfTicket_isRefused() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, run, 1, "APPROVED");
        pullRequest(organization, ticket, plan, 1, "OPEN");

        assertThrows(DataIntegrityViolationException.class, () -> pullRequest(organization, ticket, plan, 2, "OPEN"));
    }

    @Test
    void insertPullRequest_openPullRequestAfterClosedOne_isAllowed() {
        UUID organization = organization();
        UUID agent = user();
        UUID ticket = ticket(organization, agent);
        UUID run = run(organization, ticket, agent, "PLAN", "SUCCEEDED");
        UUID plan = plan(organization, ticket, agent, run, 1, "APPROVED");
        pullRequest(organization, ticket, plan, 1, "CLOSED");

        assertDoesNotThrow(() -> pullRequest(organization, ticket, plan, 2, "OPEN"));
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
