package com.korur.oba.apps.kaya.agentwork.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves that the migrations which move agent work into Kaya leave the previous release working. A scratch database
 * is migrated to 1.2.153, the schema in production, and seeded with a row in every table the previous release wrote:
 * runs, plans of two versions, a pull request and a workflow text. After the migration, every row is reachable through
 * the new tables and through the old names, and the statements the previous release issues, through the old names,
 * still read and write the same rows the new code reads and writes.
 */
class AgentWorkCompatibilityMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.153";
    private static final String AFTER = "1.2.159";
    private static final String REPOSITORY = "KorurLabs/Oba-It";

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;
    private UUID organization;
    private UUID owner;
    private UUID agent;
    private UUID boardId;

    private UUID ticketA;
    private UUID ticketB;
    private UUID planRun;
    private UUID buildRun;
    private UUID planV1;
    private UUID planV2;
    private UUID planOfB;
    private UUID pullRequest;
    private UUID workflowVersion;

    @BeforeAll
    static void createTemplate(@Autowired DataSourceProperties dataSource) throws SQLException {
        databases = ScratchDatabases.migratedTo(dataSource, BEFORE);
    }

    @AfterAll
    static void dropTemplate() throws SQLException {
        if (databases != null) {
            databases.close();
        }
    }

    @BeforeEach
    void seedProduction() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
        organization = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organization, "org " + organization);
        owner = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", owner, owner + "@example.test");
        agent = agentUser("builder");
        boardId = UUID.randomUUID();
        String prefix = "T" + boardId.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                boardId, "board " + prefix, prefix, "board-" + boardId, organization);

        ticketA = ticket("ticket a");
        ticketB = ticket("ticket b");
        workflowVersion = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.agent_workflow_versions (id, name, version_number, content, content_sha256,
                                                           source_commit, published_at, active, organization_id,
                                                           published_by_user_id)
                VALUES (?, 'agent-run-build', 1, 'workflow text', ?, ?, now(), TRUE, ?, ?)
                """, workflowVersion, "a".repeat(64), "b".repeat(40), organization, owner);

        planRun = oldRun(ticketA, "PLAN", workflowVersion);
        planV1 = oldPlan(ticketA, 1, planRun, "SUPERSEDED", null, null);
        planV2 = oldPlan(ticketA, 2, planRun, "APPROVED", owner, "looks good");
        buildRun = oldRun(ticketA, "BUILD", workflowVersion);
        jdbc.update("UPDATE kazan.ticket_agent_runs SET plan_id = ? WHERE id = ?", planV2, buildRun);
        UUID planRunOfB = oldRun(ticketB, "PLAN", null);
        planOfB = oldPlan(ticketB, 1, planRunOfB, "PROPOSED", null, null);
        pullRequest = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_pull_requests (id, repository_full_name, number, url, head_branch,
                                                              organization_id, ticket_id, plan_id, agent_run_id)
                VALUES (?, ?, 41, 'https://github.com/korurlabs/oba-it/pull/41', 'claude/a', ?, ?, ?, ?)
                """, pullRequest, REPOSITORY, organization, ticketA, planV2, buildRun);

        databases.migrate(scratchName, AFTER);
    }

    @AfterEach
    void dropScratchDatabase() throws SQLException {
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    private UUID agentUser(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, status, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id, first_name)
                VALUES (?, ?, 'ACTIVE'::shrine_identity_user_status_enum, 'AGENT'::shrine_identity_user_kind_enum,
                        'SALES_ENGINEER'::shrine_identity_agent_role_enum, 'API'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?, ?)
                """, id, id + "@agents.oba.invalid", organization, name + id);
        return id;
    }

    private UUID ticket(String title) {
        UUID ticketId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, key, type, mission_rank, board_id, created_by_id)
                VALUES (?, ?, ?, 'FEATURE'::kazan_ticket_type_enum, 'M'::kazan_mission_rank_enum, ?, ?)
                """, ticketId, title, "KEY-" + ticketId, boardId, owner);
        return ticketId;
    }

    private void assignAgent(UUID ticketId) {
        jdbc.update("INSERT INTO kazan.ticket_assignees (id, ticket_id, user_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), ticketId, agent);
    }

    /** A run the way the previous release stores it, through the old name, which is a table before the migration. */
    private UUID oldRun(UUID ticketId, String kind, UUID workflowVersionId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_runs (id, kind, state, organization_id, ticket_id, agent_user_id,
                                                     agent_owner_user_id, workflow_version_id)
                VALUES (?, ?::kazan_ticket_agent_run_kind_enum, 'SUCCEEDED'::kazan_ticket_agent_run_state_enum,
                        ?, ?, ?, ?, ?)
                """, id, kind, organization, ticketId, agent, owner, workflowVersionId);
        return id;
    }

    private UUID oldPlan(UUID ticketId, int version, UUID runId, String state, UUID decidedBy, String comment) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_plans (id, version_number, repository_full_name, content,
                                                      content_sha256, ticket_sha256, file_scope, state, decided_at,
                                                      decision_comment, organization_id, ticket_id, agent_user_id,
                                                      run_id, decided_by_user_id)
                VALUES (?, ?, ?, ?, ?, ?, ARRAY['src/a.java'], ?::kazan_ticket_agent_plan_state_enum,
                        CASE WHEN ?::uuid IS NULL THEN NULL ELSE now() END, ?, ?, ?, ?, ?, ?)
                """, id, version, REPOSITORY, "plan " + version + "\nsecond line", "c".repeat(64), "d".repeat(64),
                state, decidedBy, comment, organization, ticketId, agent, runId, decidedBy);
        return id;
    }

    private long rowCount(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    /**
     * After the migration of the seeded production rows, the runs, the pull request, the plans and the workflow text
     * are reachable through the new tables and the old names. Ticket A's two plan versions become one approved plan
     * with both versions under their old ids and the approval as feedback, with the build run and the pull request on
     * the approved version; ticket B's proposed plan becomes an open plan without feedback. The plans' repository is
     * listed in Kaya, and every run has its four-eyes owner row, the build run with its pull request.
     */
    @Test
    void migrate_productionRows_stayReachableThroughTheNewTablesAndTheOldNames() {
        assertEquals(3L, rowCount("SELECT count(*) FROM kaya.agent_runs"));
        assertEquals(3L, rowCount("SELECT count(*) FROM kazan.ticket_agent_runs"));
        assertEquals(1L, rowCount("SELECT count(*) FROM kaya.agent_pull_requests WHERE id = ?", pullRequest));
        assertEquals(1L, rowCount("SELECT count(*) FROM kazan.ticket_agent_pull_requests WHERE id = ?", pullRequest));
        assertEquals(3L, rowCount("SELECT count(*) FROM kazan.ticket_agent_plans"));
        assertEquals(1L, rowCount("SELECT count(*) FROM kazan.agent_workflow_versions"));
        assertEquals(workflowVersion, jdbc.queryForObject(
                "SELECT workflow_version_id FROM kazan.ticket_agent_runs WHERE id = ?", UUID.class, planRun));

        // The plan of ticket A: one plan, two versions with the old IDs, the decision as feedback.
        assertEquals(1L, rowCount("SELECT count(*) FROM kaya.plans WHERE ticket_id = ? AND kind = 'AGENT'", ticketA));
        assertEquals("APPROVED", jdbc.queryForObject(
                "SELECT review_state::text FROM kaya.plans WHERE ticket_id = ?", String.class, ticketA));
        assertEquals(2, jdbc.queryForObject(
                "SELECT latest_version_number FROM kaya.plans WHERE ticket_id = ?", Integer.class, ticketA));
        assertEquals(2L, rowCount("SELECT count(*) FROM kaya.plan_versions v JOIN kaya.plans p ON p.id = v.plan_id "
                + "WHERE p.ticket_id = ? AND v.source = 'AGENT_RUN'", ticketA));
        assertEquals(List.of(planV1, planV2).size(), rowCount(
                "SELECT count(*) FROM kaya.agent_plan_versions WHERE id IN (?, ?)", planV1, planV2));
        assertEquals("plan 2\nsecond line", jdbc.queryForObject("""
                SELECT v.content FROM kaya.plan_versions v JOIN kaya.agent_plan_versions a ON a.plan_version_id = v.id
                WHERE a.id = ?
                """, String.class, planV2));
        assertEquals(1L, rowCount("SELECT count(*) FROM kaya.plan_feedback f JOIN kaya.plans p ON p.id = f.plan_id "
                + "WHERE p.ticket_id = ? AND f.decision = 'APPROVE' AND f.comment = 'looks good' "
                + "AND f.reviewer_id = ?", ticketA, owner));
        assertEquals(planV2, jdbc.queryForObject(
                "SELECT plan_id FROM kaya.agent_runs WHERE id = ?", UUID.class, buildRun));
        assertEquals(planV2, jdbc.queryForObject(
                "SELECT plan_id FROM kaya.agent_pull_requests WHERE id = ?", UUID.class, pullRequest));

        // The plan of ticket B: proposed, so open, without a decision.
        assertEquals("OPEN", jdbc.queryForObject(
                "SELECT review_state::text FROM kaya.plans WHERE ticket_id = ?", String.class, ticketB));
        assertEquals(0L, rowCount("SELECT count(*) FROM kaya.plan_feedback f JOIN kaya.plans p ON p.id = f.plan_id "
                + "WHERE p.ticket_id = ?", ticketB));
        assertEquals(planOfB, jdbc.queryForObject(
                "SELECT id FROM kaya.agent_plan_versions WHERE ticket_id = ?", UUID.class, ticketB));

        // The repository the plans name is listed in Kaya, in the form Kaya stores it.
        assertEquals(1L, rowCount("SELECT count(*) FROM kaya.repositories WHERE organization_id = ? "
                + "AND remote_url = 'github.com/korurlabs/oba-it'", organization));

        // Four-eyes: every run has its row, and the pull request sits on the run that opened it.
        assertEquals(3L, rowCount("SELECT count(*) FROM kazan.agent_run_owners WHERE organization_id = ?", organization));
        assertEquals(1L, rowCount("SELECT count(*) FROM kazan.agent_run_owners WHERE agent_run_id = ? "
                + "AND agent_owner_user_id = ? AND repository_full_name = ? AND pr_number = 41",
                buildRun, owner, REPOSITORY));
    }

    /**
     * After the migration, the old name of the runs has exactly the previous release's columns in their order, and the
     * old name of the pull requests has 24 columns, so the previous release still finds every column it reads and
     * writes.
     */
    @Test
    void oldNames_haveTheColumnsOfThePreviousRelease() {
        List<String> runColumns = jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'kazan' AND table_name = 'ticket_agent_runs' ORDER BY ordinal_position
                """, String.class);
        assertEquals(List.of("id", "kind", "state", "review_comments", "fire_status", "fire_count", "fired_at",
                "session_id", "session_url", "failure_reason", "failure_detail", "deadline_at", "started_at",
                "finished_at", "served_title", "served_description", "served_sha256", "organization_id", "ticket_id",
                "agent_user_id", "agent_owner_user_id", "plan_id", "workflow_version_id", "sent_by_user_id",
                "waiting_for_ticket_id", "created_at", "updated_at"), runColumns);
        assertEquals(24, jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'kazan' AND table_name = 'ticket_agent_pull_requests'
                """, String.class).size());
    }

    /**
     * The previous release's statements through the old names reach the new tables: a run it inserts is a new run with
     * its ticket copy, agent assignee and owner row and no release number; a second open run of the ticket is refused
     * by the index it matches by name; its locking read, conditional cancel and state read work; its proposed and then
     * rejected plan becomes an open and then changes-requested plan with feedback; its linked pull request reaches the
     * new pull requests with its owner row; and its ticket change reaches the ticket copy.
     */
    @Test
    void previousRelease_writingThroughTheOldNames_reachesTheNewCode() {
        UUID ticketC = ticket("ticket c");
        assignAgent(ticketC);

        UUID runId = UUID.randomUUID();
        UUID returned = jdbc.queryForObject("""
                INSERT INTO kazan.ticket_agent_runs (id, kind, state, organization_id, ticket_id, agent_user_id,
                                                     agent_owner_user_id)
                VALUES (?, 'PLAN'::kaya_agent_run_kind_enum, 'QUEUED'::kaya_agent_run_state_enum, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, runId, organization, ticketC, agent, owner);
        assertEquals(runId, returned);
        assertEquals(1L, rowCount("SELECT count(*) FROM kaya.agent_runs WHERE id = ?", runId));
        assertEquals(1L, rowCount("SELECT count(*) FROM kaya.agent_tickets WHERE ticket_id = ?", ticketC));
        assertEquals(1L, rowCount("SELECT count(*) FROM kaya.agent_ticket_assignees WHERE ticket_id = ? "
                + "AND agent_user_id = ?", ticketC, agent));
        assertEquals(1L, rowCount("SELECT count(*) FROM kazan.agent_run_owners WHERE agent_run_id = ?", runId));
        assertNull(jdbc.queryForObject("SELECT release_number FROM kaya.agent_runs WHERE id = ?", Integer.class, runId));

        // A second open run of the ticket is refused by the index the previous release matches by name.
        DataIntegrityViolationException refused = assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("""
                        INSERT INTO kazan.ticket_agent_runs (id, kind, state, organization_id, ticket_id,
                                                             agent_user_id, agent_owner_user_id)
                        VALUES (?, 'PLAN'::kaya_agent_run_kind_enum, 'QUEUED'::kaya_agent_run_state_enum, ?, ?, ?, ?)
                        """, UUID.randomUUID(), organization, ticketC, agent, owner));
        assertTrue(refused.getMessage().contains("ticket_agent_runs_ticket_id_active_uk"), refused.getMessage());

        // The statements of its listeners and sweepers: a locking read, an update, a read of the new state.
        assertEquals(runId, jdbc.queryForObject(
                "SELECT id FROM kazan.ticket_agent_runs WHERE id = ? FOR UPDATE", UUID.class, runId));
        assertEquals(1, jdbc.update("""
                UPDATE kazan.ticket_agent_runs SET state = 'CANCELLED'::kaya_agent_run_state_enum, updated_at = now()
                WHERE id = ? AND state IN ('QUEUED'::kaya_agent_run_state_enum, 'RUNNING'::kaya_agent_run_state_enum)
                """, runId));
        assertEquals("CANCELLED", jdbc.queryForObject(
                "SELECT state::text FROM kaya.agent_runs WHERE id = ?", String.class, runId));

        // A plan it proposes, then decides, reaches the plan of the new code.
        UUID run2 = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_runs (id, kind, state, organization_id, ticket_id, agent_user_id,
                                                     agent_owner_user_id)
                VALUES (?, 'PLAN'::kaya_agent_run_kind_enum, 'RUNNING'::kaya_agent_run_state_enum, ?, ?, ?, ?)
                """, run2, organization, ticketC, agent, owner);
        UUID plan = oldPlan(ticketC, 1, run2, "PROPOSED", null, null);
        assertEquals("OPEN", jdbc.queryForObject(
                "SELECT review_state::text FROM kaya.plans WHERE ticket_id = ?", String.class, ticketC));
        jdbc.update("UPDATE kazan.ticket_agent_plans SET state = 'REJECTED', decided_at = now(), "
                + "decided_by_user_id = ?, decision_comment = NULL WHERE id = ?", owner, plan);
        assertEquals("CHANGES_REQUESTED", jdbc.queryForObject(
                "SELECT review_state::text FROM kaya.plans WHERE ticket_id = ?", String.class, ticketC));
        assertEquals(1L, rowCount("SELECT count(*) FROM kaya.plan_feedback f JOIN kaya.plans p ON p.id = f.plan_id "
                + "WHERE p.ticket_id = ? AND f.decision = 'REQUEST_CHANGES' AND f.comment IS NOT NULL", ticketC));

        // A pull request it links, on the plan it imported, reaches the pull request of the new code and its owner row.
        jdbc.update("UPDATE kazan.ticket_agent_runs SET state = 'SUCCEEDED'::kaya_agent_run_state_enum WHERE id = ?",
                run2);
        UUID buildId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_runs (id, kind, state, organization_id, ticket_id, agent_user_id,
                                                     agent_owner_user_id, plan_id)
                VALUES (?, 'BUILD'::kaya_agent_run_kind_enum, 'RUNNING'::kaya_agent_run_state_enum, ?, ?, ?, ?, ?)
                """, buildId, organization, ticketC, agent, owner, plan);
        UUID prId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_pull_requests (id, repository_full_name, number, url, head_branch,
                                                              organization_id, ticket_id, plan_id, agent_run_id)
                VALUES (?, ?, 77, 'https://github.com/korurlabs/oba-it/pull/77', 'claude/c', ?, ?, ?, ?)
                """, prId, REPOSITORY, organization, ticketC, plan, buildId);
        assertEquals(1L, rowCount("SELECT count(*) FROM kaya.agent_pull_requests WHERE id = ?", prId));
        assertEquals(1L, rowCount("SELECT count(*) FROM kazan.agent_run_owners WHERE agent_run_id = ? "
                + "AND pr_number = 77", buildId));

        // A change to the ticket on the previous release reaches the copy.
        jdbc.update("UPDATE kazan.tickets SET title = 'renamed', status = 'DONE'::kazan_ticket_status_enum "
                + "WHERE id = ?", ticketC);
        assertEquals("renamed", jdbc.queryForObject(
                "SELECT title FROM kaya.agent_tickets WHERE ticket_id = ?", String.class, ticketC));
        assertEquals("DONE", jdbc.queryForObject(
                "SELECT stage::text FROM kaya.agent_tickets WHERE ticket_id = ?", String.class, ticketC));
    }

    /**
     * A build run the new code inserts into the new table without a state reads as QUEUED through the old name of the
     * runs and gets its four-eyes owner row, so the previous release sees the new code's runs.
     */
    @Test
    void newCode_writingTheNewTables_isVisibleThroughTheOldNames() {
        UUID ticketC = ticket("ticket c");
        jdbc.update("""
                INSERT INTO kaya.agent_tickets (ticket_id, ticket_key, title, stage, organization_id, board_id)
                VALUES (?, 'K-9', 't', 'TODO'::kaya_agent_ticket_stage_enum, ?, ?)
                """, ticketC, organization, boardId);
        UUID runId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kaya.agent_runs (id, kind, organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                             release_number)
                VALUES (?, 'BUILD'::kaya_agent_run_kind_enum, ?, ?, ?, ?, 12)
                """, runId, organization, ticketC, agent, owner);
        assertEquals("QUEUED", jdbc.queryForObject(
                "SELECT state::text FROM kazan.ticket_agent_runs WHERE id = ?", String.class, runId));
        assertEquals(1L, rowCount("SELECT count(*) FROM kazan.agent_run_owners WHERE agent_run_id = ?", runId));
    }
}
