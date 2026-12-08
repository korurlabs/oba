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
 * Proves V1_2_189 (the vulnerability and risk a ticket links to) on a scratch database: the schema is migrated to
 * 1.2.187, tickets as they existed are seeded and the migration is applied. It checks that existing tickets stay
 * unlinked, the constraint and index names, the foreign keys that refuse an unknown target, and that a hard delete
 * of a vulnerability or a risk keeps its tickets and clears only the link.
 *
 * The schema at 1.2.187 is built once for the class and every test migrates its own copy on the server of the
 * application's database (see ScratchDatabases), so the database the application runs on is never touched.
 */
class TicketComplianceLinksMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.187";
    private static final String AFTER = "1.2.189";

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

    private UUID vulnerability() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.vulnerabilities (id, organization_id, number, key, title, impact_score)
                VALUES (?, ?, 1, 'KVE-01', 'Unpatched host', 5.5)
                """, id, organizationId);
        return id;
    }

    private UUID risk() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.compliance_risks (id, organization_id, number, key, title, owner_role, likelihood,
                    impact, treatment, status, approval)
                VALUES (?, ?, 1, 'KRSK-01', 'Data leak', 'CISO', 5, 4,
                    'REDUCTION'::kazan_compliance_risk_treatment_enum, 'OPEN'::kazan_compliance_risk_status_enum,
                    'DRAFT'::kazan_compliance_risk_approval_enum)
                """, id, organizationId);
        return id;
    }

    private void link(UUID ticketId, UUID vulnerabilityId, UUID riskId) {
        jdbc.update("UPDATE kazan.tickets SET vulnerability_id = ?, risk_id = ? WHERE id = ?", vulnerabilityId,
                riskId, ticketId);
    }

    private Map<String, Object> linksOf(UUID ticketId) {
        return jdbc.queryForMap("SELECT vulnerability_id, risk_id FROM kazan.tickets WHERE id = ?", ticketId);
    }

    @Test
    void existingTickets_stayUnlinked() {
        UUID existing = ticket();

        migrate();

        Map<String, Object> links = linksOf(existing);
        assertThat(links.get("vulnerability_id")).isNull();
        assertThat(links.get("risk_id")).isNull();
    }

    @Test
    void columns_areNullableUuids() {
        migrate();

        List<Map<String, Object>> columns = jdbc.queryForList("""
                SELECT column_name, data_type, is_nullable FROM information_schema.columns
                WHERE table_schema = 'kazan' AND table_name = 'tickets'
                  AND column_name IN ('vulnerability_id', 'risk_id') ORDER BY column_name
                """);
        assertThat(columns).hasSize(2);
        for (Map<String, Object> column : columns) {
            assertThat(column).containsEntry("data_type", "uuid").containsEntry("is_nullable", "YES");
        }
    }

    @Test
    void partialIndexes_existWithTheirNamesAndPredicates() {
        migrate();

        List<String> definitions = jdbc.queryForList("""
                SELECT indexdef FROM pg_indexes WHERE schemaname = 'kazan' AND tablename = 'tickets'
                  AND indexname IN ('tickets_vulnerability_id_idx', 'tickets_risk_id_idx') ORDER BY indexname
                """, String.class);
        assertThat(definitions).hasSize(2);
        assertThat(definitions.get(0)).contains("(risk_id)").contains("WHERE (risk_id IS NOT NULL)");
        assertThat(definitions.get(1)).contains("(vulnerability_id)")
                .contains("WHERE (vulnerability_id IS NOT NULL)");
    }

    @Test
    void foreignKeys_existWithTheirNamesAndSetNullOnDelete() {
        migrate();

        List<Map<String, Object>> keys = jdbc.queryForList("""
                SELECT conname, confdeltype::text AS delete_rule FROM pg_constraint
                WHERE conrelid = 'kazan.tickets'::regclass
                  AND conname IN ('tickets_vulnerability_id_fk', 'tickets_risk_id_fk') ORDER BY conname
                """);
        assertThat(keys).hasSize(2);
        // 'n' is ON DELETE SET NULL.
        for (Map<String, Object> key : keys) {
            assertThat(key).containsEntry("delete_rule", "n");
        }
    }

    @Test
    void ticket_cannotNameAnUnknownVulnerabilityOrRisk() {
        UUID ticketId = ticket();
        migrate();

        assertThatThrownBy(() -> link(ticketId, UUID.randomUUID(), null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("tickets_vulnerability_id_fk");
        assertThatThrownBy(() -> link(ticketId, null, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("tickets_risk_id_fk");
    }

    @Test
    void hardDeletingAVulnerability_keepsItsTicketsAndClearsOnlyTheirVulnerability() {
        migrate();
        UUID vulnerabilityId = vulnerability();
        UUID riskId = risk();
        UUID ticketId = ticket();
        link(ticketId, vulnerabilityId, riskId);

        jdbc.update("DELETE FROM kazan.vulnerabilities WHERE id = ?", vulnerabilityId);

        Map<String, Object> links = linksOf(ticketId);
        assertThat(links.get("vulnerability_id")).isNull();
        assertThat(links.get("risk_id")).isEqualTo(riskId);
    }

    @Test
    void hardDeletingARisk_keepsItsTicketsAndClearsOnlyTheirRisk() {
        migrate();
        UUID vulnerabilityId = vulnerability();
        UUID riskId = risk();
        UUID ticketId = ticket();
        link(ticketId, vulnerabilityId, riskId);

        jdbc.update("DELETE FROM kazan.compliance_risks WHERE id = ?", riskId);

        Map<String, Object> links = linksOf(ticketId);
        assertThat(links.get("vulnerability_id")).isEqualTo(vulnerabilityId);
        assertThat(links.get("risk_id")).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.tickets WHERE id = ?", Long.class, ticketId))
                .isEqualTo(1L);
    }

    @Test
    void softDeletingATarget_keepsTheIdOnTheTicket() {
        migrate();
        UUID vulnerabilityId = vulnerability();
        UUID ticketId = ticket();
        link(ticketId, vulnerabilityId, null);

        jdbc.update("UPDATE kazan.vulnerabilities SET deleted = TRUE WHERE id = ?", vulnerabilityId);

        assertThat(linksOf(ticketId).get("vulnerability_id")).isEqualTo(vulnerabilityId);
    }
}
