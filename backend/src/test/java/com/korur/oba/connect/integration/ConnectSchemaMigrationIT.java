package com.korur.oba.connect.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves that the connection tables live in schema connect against the migrated PostgreSQL schema, and that shrine
 * keeps only updatable views under the old names, so the previous release still reads and writes the same rows.
 */
class ConnectSchemaMigrationIT extends ObaIntegrationTest {

    private static final List<String> CONNECTION_TABLES = List.of(
            "azure_connections",
            "azure_connection_subscriptions",
            "apple_connections",
            "apple_acme_accounts",
            "apple_acme_orders",
            "apple_acme_nonces");

    private static final String TABLE_COUNT = """
            SELECT count(*) FROM information_schema.tables
            WHERE table_schema = ? AND table_name = ? AND table_type = ?
            """;

    @Test
    void connectionTables_liveInSchemaConnect() {
        for (String table : CONNECTION_TABLES) {
            assertThat(count(TABLE_COUNT, "connect", table, "BASE TABLE")).as(table).isEqualTo(1L);
        }
    }

    @Test
    void connectionTables_leaveNoTableInSchemaShrine() {
        for (String table : CONNECTION_TABLES) {
            assertThat(count(TABLE_COUNT, "shrine", table, "BASE TABLE")).as(table).isZero();
        }
    }

    @Test
    void oldNames_remainViewsInSchemaShrine() {
        for (String table : CONNECTION_TABLES) {
            assertThat(count(TABLE_COUNT, "shrine", table, "VIEW")).as(table).isEqualTo(1L);
        }
    }

    @Test
    void insertThroughOldName_reachesTheMovedTable() {
        // Arrange
        Organization organization = createOrganization();
        UUID id = UUID.randomUUID();

        // Act
        jdbcTemplate.update("""
                INSERT INTO shrine.azure_connections (id, name, tenant_id, client_id, subject, organization_id)
                VALUES (?, 'Production', ?, NULL, ?, ?)
                """, id, UUID.randomUUID(), "subject-" + id, organization.getId());

        // Assert
        assertThat(count("SELECT count(*) FROM connect.azure_connections WHERE id = ?", id)).isEqualTo(1L);
    }
}
