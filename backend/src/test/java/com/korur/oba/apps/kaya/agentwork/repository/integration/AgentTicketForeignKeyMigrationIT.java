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

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves the migrations that copy the tickets of agent work into Kaya and move the agent run tables into schema
 * kaya, on a scratch database migrated to 1.2.153, the schema in production, and seeded with runs on tickets.
 *
 * The moved runs keep their rows, ticket and waited-for ticket; every ticket a run refers to gets a copy without
 * assignees, no Kaya table keeps a foreign key into the ticket app, and a ticket that is neither assigned to an agent
 * nor referenced stays out of the copy. Of the old tables only the plans stay in Kazan, because the previous release
 * still writes them.
 */
class AgentTicketForeignKeyMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.153";
    private static final String AFTER = "1.2.159";

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;
    private UUID organization;
    private UUID user;
    private UUID boardId;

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
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
        organization = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organization, "org " + organization);
        user = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", user, user + "@example.test");
        boardId = UUID.randomUUID();
        String prefix = "T" + boardId.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                boardId, "board " + prefix, prefix, "board-" + boardId, organization);
    }

    @AfterEach
    void dropScratchDatabase() throws SQLException {
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    private UUID ticket(boolean deleted) {
        UUID ticketId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, key, type, mission_rank, board_id, created_by_id, deleted)
                VALUES (?, 'ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'M'::kazan_mission_rank_enum, ?, ?, ?)
                """, ticketId, "KEY-" + ticketId, boardId, user, deleted);
        return ticketId;
    }

    private UUID productionRun(UUID ticketId, UUID waitingForTicketId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.ticket_agent_runs (id, kind, organization_id, ticket_id, agent_user_id,
                                                     agent_owner_user_id, waiting_for_ticket_id)
                VALUES (?, 'BUILD'::kazan_ticket_agent_run_kind_enum, ?, ?, ?, ?, ?)
                """, id, organization, ticketId, user, user, waitingForTicketId);
        return id;
    }

    private UUID run(UUID ticketId, UUID waitingForTicketId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kaya.agent_runs (id, kind, organization_id, ticket_id, agent_user_id,
                                             agent_owner_user_id, waiting_for_ticket_id)
                VALUES (?, 'BUILD'::kaya_agent_run_kind_enum, ?, ?, ?, ?, ?)
                """, id, organization, ticketId, user, user, waitingForTicketId);
        return id;
    }

    private long copies(UUID ticketId) {
        return jdbc.queryForObject("SELECT count(*) FROM kaya.agent_tickets WHERE ticket_id = ?", Long.class, ticketId);
    }

    /**
     * After the migrations, the live and the deleted ticket that the two runs are on each have one copy in Kaya: the
     * live ticket's copy carries its organization and board and no deletion time, and the deleted ticket's copy has
     * one. The waited-for ticket and an unrelated ticket get no copy, and no assignee is copied. Both runs move to
     * schema kaya with their ticket and waited-for ticket, and of the old agent tables only the plans stay in Kazan.
     */
    @Test
    void migrate_runsOnTicketsWithoutAgent_movesTheRowsAndCopiesTheirTicketsWithoutAssignees() {
        UUID runTicket = ticket(false);
        UUID deletedTicket = ticket(true);
        UUID waitingTicket = ticket(false);
        UUID unrelatedTicket = ticket(false);
        UUID runId = productionRun(runTicket, waitingTicket);
        UUID deletedRunId = productionRun(deletedTicket, null);

        databases.migrate(scratchName, AFTER);

        assertEquals(1L, copies(runTicket));
        assertEquals(1L, copies(deletedTicket));
        assertEquals(0L, copies(waitingTicket));
        assertEquals(0L, copies(unrelatedTicket));
        assertEquals(0L, jdbc.queryForObject("SELECT count(*) FROM kaya.agent_ticket_assignees", Long.class));
        assertEquals(organization, jdbc.queryForObject(
                "SELECT organization_id FROM kaya.agent_tickets WHERE ticket_id = ?", UUID.class, runTicket));
        assertEquals(boardId, jdbc.queryForObject(
                "SELECT board_id FROM kaya.agent_tickets WHERE ticket_id = ?", UUID.class, runTicket));
        assertNull(jdbc.queryForObject(
                "SELECT deleted_at FROM kaya.agent_tickets WHERE ticket_id = ?", Object.class, runTicket));
        assertEquals(1L, jdbc.queryForObject(
                "SELECT count(*) FROM kaya.agent_tickets WHERE ticket_id = ? AND deleted_at IS NOT NULL",
                Long.class, deletedTicket));
        assertEquals(2L, jdbc.queryForObject("SELECT count(*) FROM kaya.agent_runs", Long.class));
        assertEquals(runTicket, jdbc.queryForObject(
                "SELECT ticket_id FROM kaya.agent_runs WHERE id = ?", UUID.class, runId));
        assertEquals(waitingTicket, jdbc.queryForObject(
                "SELECT waiting_for_ticket_id FROM kaya.agent_runs WHERE id = ?", UUID.class, runId));
        assertEquals(deletedTicket, jdbc.queryForObject(
                "SELECT ticket_id FROM kaya.agent_runs WHERE id = ?", UUID.class, deletedRunId));
        assertEquals(List.of("ticket_agent_plans"), jdbc.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = 'kazan' AND tablename LIKE 'ticket_agent_%'",
                String.class));
    }

    /**
     * After the migrations, no foreign key of schema kaya refers to a Kazan table, a run on a ticket without a copy is
     * refused by the database, and a run on a copied ticket is stored even when its waited-for ticket is unknown.
     */
    @Test
    void migrate_afterwards_noKayaTableRefersToKazanAndRunsRefuseUnknownTickets() {
        databases.migrate(scratchName, AFTER);

        List<String> kazanReferences = jdbc.queryForList("""
                SELECT c.conrelid::regclass || '.' || c.conname
                FROM pg_constraint c
                WHERE c.contype = 'f' AND c.connamespace = 'kaya'::regnamespace
                  AND c.confrelid::regclass::text LIKE 'kazan.%'
                """, String.class);
        assertEquals(List.of(), kazanReferences);

        assertThrows(DataIntegrityViolationException.class, () -> run(UUID.randomUUID(), null));
        UUID waiting = UUID.randomUUID();
        UUID copiedTicket = ticket(false);
        jdbc.update("""
                INSERT INTO kaya.agent_tickets (ticket_id, ticket_key, title, stage, organization_id, board_id)
                VALUES (?, 'K-1', 't', 'TODO'::kaya_agent_ticket_stage_enum, ?, ?)
                """, copiedTicket, organization, boardId);
        run(copiedTicket, waiting);
        assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM kaya.agent_runs WHERE waiting_for_ticket_id = ?",
                Long.class, waiting));
    }
}
