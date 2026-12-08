package com.korur.oba.apps.kazan.ticket.repository.integration;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves V1_2_194 (the control a ticket links to) on a scratch database: the schema is migrated to 1.2.189, tickets
 * as they existed are seeded and the migration is applied. It checks that existing tickets stay unlinked, the
 * constraint and index names, the foreign key that refuses an unknown control, and that a hard delete of a control
 * keeps its tickets and clears the link.
 *
 * The schema at 1.2.189 is built once for the class and every test migrates its own copy on the server of the
 * application's database (see ScratchDatabases), so the database the application runs on is never touched.
 */
class TicketControlMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.189";
    private static final String AFTER = "1.2.194";

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;
    private UUID organizationId;
    private UUID userId;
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
        organizationId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", organizationId,
                "org " + organizationId);
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", userId, userId + "@example.test");
        boardId = UUID.randomUUID();
        String prefix = "T" + boardId.toString().replace("-", "").substring(0, 8).toUpperCase();
        jdbc.update("INSERT INTO kazan.boards (id, name, prefix, slug, organization_id) VALUES (?, ?, ?, ?, ?)",
                boardId, "board " + prefix, prefix, "board-" + boardId, organizationId);
    }

    @AfterEach
    void dropScratchDatabase() throws SQLException {
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    private void migrate() {
        databases.migrate(scratchName, AFTER);
    }

    // ---- seeding helpers ----

    private UUID ticket() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.tickets (id, title, key, type, mission_rank, board_id, created_by_id)
                VALUES (?, 'ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'M'::kazan_mission_rank_enum, ?, ?)
                """, id, "KEY-" + id, boardId, userId);
        return id;
    }

    private UUID control() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.compliance_controls (id, organization_id, number, key, name, expected, weight)
                VALUES (?, ?, 1, 'KCTL-01', 'Patch management', 'expected', 5)
                """, id, organizationId);
        return id;
    }

    private void link(UUID ticketId, UUID controlId) {
        jdbc.update("UPDATE kazan.tickets SET control_id = ? WHERE id = ?", controlId, ticketId);
    }

    private Object controlOf(UUID ticketId) {
        return jdbc.queryForMap("SELECT control_id FROM kazan.tickets WHERE id = ?", ticketId).get("control_id");
    }

    @Test
    void existingTickets_stayUnlinked() {
        UUID existing = ticket();

        migrate();

        assertThat(controlOf(existing)).isNull();
    }

    @Test
    void column_isANullableUuid() {
        migrate();

        List<Map<String, Object>> columns = jdbc.queryForList("""
                SELECT data_type, is_nullable FROM information_schema.columns
                WHERE table_schema = 'kazan' AND table_name = 'tickets' AND column_name = 'control_id'
                """);
        assertThat(columns).hasSize(1);
        assertThat(columns.get(0)).containsEntry("data_type", "uuid").containsEntry("is_nullable", "YES");
    }

    @Test
    void partialIndex_existsWithItsNameAndPredicate() {
        migrate();

        List<String> definitions = jdbc.queryForList("""
                SELECT indexdef FROM pg_indexes WHERE schemaname = 'kazan' AND tablename = 'tickets'
                  AND indexname = 'tickets_control_id_idx'
                """, String.class);
        assertThat(definitions).hasSize(1);
        assertThat(definitions.get(0)).contains("(control_id)").contains("WHERE (control_id IS NOT NULL)");
    }

    @Test
    void foreignKey_existsWithItsNameAndSetNullOnDelete() {
        migrate();

        List<Map<String, Object>> keys = jdbc.queryForList("""
                SELECT conname, confdeltype::text AS delete_rule FROM pg_constraint
                WHERE conrelid = 'kazan.tickets'::regclass AND conname = 'tickets_control_id_fk'
                """);
        assertThat(keys).hasSize(1);
        // 'n' is ON DELETE SET NULL.
        assertThat(keys.get(0)).containsEntry("delete_rule", "n");
    }

    @Test
    void ticket_cannotNameAnUnknownControl() {
        UUID ticketId = ticket();
        migrate();

        assertThatThrownBy(() -> link(ticketId, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("tickets_control_id_fk");
    }

    @Test
    void hardDeletingAControl_keepsItsTicketsAndClearsTheLink() {
        migrate();
        UUID controlId = control();
        UUID ticketId = ticket();
        link(ticketId, controlId);
        assertThat(controlOf(ticketId)).isEqualTo(controlId);

        jdbc.update("DELETE FROM kazan.compliance_controls WHERE id = ?", controlId);

        assertThat(controlOf(ticketId)).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.tickets WHERE id = ?", Long.class, ticketId))
                .isEqualTo(1L);
    }
}
