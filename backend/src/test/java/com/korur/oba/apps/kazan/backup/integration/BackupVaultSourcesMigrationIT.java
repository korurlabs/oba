package com.korur.oba.apps.kazan.backup.integration;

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
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves the data conversion of V1_2_184 and V1_2_185 (storage account sources, vaults, run status) on a
 * scratch database: the schema is migrated to 1.2.183, sources and runs as they existed are seeded, and the two
 * migrations are applied. It checks every old status and run kind, the renamed and new columns, and the
 * constraints and delete rules that follow.
 *
 * The schema at 1.2.183 is built once for the class and every test migrates its own copy on the server of the
 * application's database (see ScratchDatabases), so the database the application runs on is never touched.
 */
class BackupVaultSourcesMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.183";
    private static final String AFTER = "1.2.185";

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;
    private UUID organizationId;
    private UUID connectionId;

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
        connectionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.azure_connections (id, name, tenant_id, client_id, subject, status, organization_id)
                VALUES (?, 'Production', ?, ?, ?, 'CONNECTED'::shrine_azure_connection_status_enum, ?)
                """, connectionId, UUID.randomUUID(), UUID.randomUUID(), "subject-" + connectionId, organizationId);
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

    // ---- seeding helpers (the schema as of 1.2.183) ----

    private UUID oldSource(String name, String status, boolean withBackup) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, server_name, name, status, last_backup_at)
                VALUES (?, ?, ?, 'AZURE_POSTGRESQL_FLEXIBLE'::kazan_backup_system_enum, ?, ?, 'prod', ?, ?,
                    ?::kazan_backup_source_status_enum, CASE WHEN ? THEN now() ELSE NULL END)
                """, id, organizationId, connectionId, "/subscriptions/" + UUID.randomUUID()
                + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/flexibleServers/" + name,
                UUID.randomUUID(), "server-" + name, name, status, withBackup);
        return id;
    }

    private UUID oldRun(UUID sourceId, String name, String kind) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.backup_runs (id, organization_id, source_id, external_name, kind, completed_at,
                    synced_at)
                VALUES (?, ?, ?, ?, ?::kazan_backup_run_kind_enum, TIMESTAMPTZ '2026-12-01 02:00:00+00', now())
                """, id, organizationId, sourceId, name, kind);
        return id;
    }

    private Map<String, Object> sourceRow(UUID id) {
        return jdbc.queryForMap("SELECT status::text AS status, status_reason::text AS status_reason, resource_name, "
                + "vault_id, backup_instance_id FROM kazan.backup_sources WHERE id = ?", id);
    }

    @Test
    void everyOldStatus_getsItsNewStatusAndReason() {
        UUID pending = oldSource("pending", "PENDING", false);
        UUID healthy = oldSource("healthy", "HEALTHY", true);
        UUID staleWithBackup = oldSource("stale-with", "STALE", true);
        UUID staleWithout = oldSource("stale-without", "STALE", false);
        UUID failing = oldSource("failing", "FAILING", false);

        migrate();

        assertThat(sourceRow(pending)).containsEntry("status", "PENDING").containsEntry("status_reason", "NOT_CHECKED");
        assertThat(sourceRow(healthy)).containsEntry("status", "HEALTHY")
                .containsEntry("status_reason", "RECENT_BACKUP");
        assertThat(sourceRow(staleWithBackup)).containsEntry("status", "NEEDS_ATTENTION")
                .containsEntry("status_reason", "LAST_BACKUP_TOO_OLD");
        assertThat(sourceRow(staleWithout)).containsEntry("status", "NO_BACKUPS")
                .containsEntry("status_reason", "NO_BACKUPS");
        assertThat(sourceRow(failing)).containsEntry("status", "FAILING")
                .containsEntry("status_reason", "CHECK_FAILED");
    }

    @Test
    void serverName_becomesResourceName_andTheNewSettingsAreEmpty() {
        UUID source = oldSource("prod", "HEALTHY", true);

        migrate();

        Map<String, Object> row = sourceRow(source);
        assertThat(row).containsEntry("resource_name", "server-prod");
        assertThat(row.get("vault_id")).isNull();
        assertThat(row.get("backup_instance_id")).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.backup_sources WHERE id = ? "
                + "AND vault_copy_enabled IS NULL AND schedule_time IS NULL AND schedule_period IS NULL", Long.class,
                source)).isEqualTo(1L);
    }

    @Test
    void everyOldRunKind_becomesItsStarterAndEveryRunCompleted() {
        UUID source = oldSource("prod", "HEALTHY", true);
        UUID full = oldRun(source, "full", "FULL");
        UUID other = oldRun(source, "other", "OTHER");
        UUID onDemand = oldRun(source, "on-demand", "ON_DEMAND");

        migrate();

        assertThat(runStarter(full)).isEqualTo("SCHEDULED");
        assertThat(runStarter(other)).isEqualTo("SCHEDULED");
        assertThat(runStarter(onDemand)).isEqualTo("MANUAL");
        for (UUID run : new UUID[] {full, other, onDemand}) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.backup_runs WHERE id = ? "
                    + "AND status = 'COMPLETED' AND started_at = finished_at AND duration_seconds IS NULL "
                    + "AND error_code IS NULL", Long.class, run)).isEqualTo(1L);
        }
    }

    @Test
    void storageBlobSystem_canBeUsedAfterTheMigration() {
        migrate();

        jdbc.update("""
                INSERT INTO kazan.backup_sources (organization_id, connection_id, system, resource_id, subscription_id,
                    resource_group, resource_name, name)
                VALUES (?, ?, 'AZURE_STORAGE_BLOB', '/subscriptions/x/storageAccounts/stdata', ?, 'rg', 'stdata', 'Docs')
                """, organizationId, connectionId, UUID.randomUUID());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.backup_sources WHERE system::text = "
                + "'AZURE_STORAGE_BLOB'", Long.class)).isEqualTo(1L);
    }

    @Test
    void completedRunWithoutFinish_isRefused_butARunInProgressMayHaveNone() {
        UUID source = oldSource("prod", "PENDING", false);
        migrate();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO kazan.backup_runs (organization_id, source_id, external_name, started_by, status,
                    started_at, synced_at)
                VALUES (?, ?, 'x', 'MANUAL', 'COMPLETED', now(), now())
                """, organizationId, source)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_runs_finished_at_ck");
        jdbc.update("""
                INSERT INTO kazan.backup_runs (organization_id, source_id, external_name, started_by, status,
                    started_at, synced_at)
                VALUES (?, ?, 'y', 'MANUAL', 'IN_PROGRESS', now(), now())
                """, organizationId, source);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO kazan.backup_runs (organization_id, source_id, external_name, started_by, status,
                    started_at, finished_at, duration_seconds, synced_at)
                VALUES (?, ?, 'z', 'MANUAL', 'FAILED', now(), now(), -1, now())
                """, organizationId, source)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_runs_duration_seconds_ck");
    }

    @Test
    void vault_isUniquePerOrganizationIgnoringCase_andDeletingItKeepsItsSources() {
        migrate();
        UUID vaultId = UUID.randomUUID();
        String resourceId = "/subscriptions/" + UUID.randomUUID()
                + "/resourceGroups/rg/providers/Microsoft.DataProtection/backupVaults/Vault-1";
        insertVault(vaultId, resourceId);

        assertThatThrownBy(() -> insertVault(UUID.randomUUID(), resourceId.toLowerCase()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_vaults_organization_id_resource_id_uk");
        UUID sourceId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, resource_name, name, vault_id)
                VALUES (?, ?, ?, 'AZURE_STORAGE_BLOB', '/subscriptions/x/storageAccounts/a', ?, 'rg', 'a', 'A', ?)
                """, sourceId, organizationId, connectionId, UUID.randomUUID(), vaultId);

        jdbc.update("DELETE FROM kazan.backup_vaults WHERE id = ?", vaultId);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.backup_sources WHERE id = ? "
                + "AND vault_id IS NULL", Long.class, sourceId)).isEqualTo(1L);
    }

    @Test
    void connectionOfAFollowedVault_cannotBeDeleted() {
        migrate();
        insertVault(UUID.randomUUID(), "/subscriptions/" + UUID.randomUUID()
                + "/resourceGroups/rg/providers/Microsoft.DataProtection/backupVaults/v");

        assertThatThrownBy(() -> jdbc.update("DELETE FROM shrine.azure_connections WHERE id = ?", connectionId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_vaults_connection_id_fk");
    }

    @Test
    void containers_areUniquePerSource_andGoWithTheirSource() {
        migrate();
        UUID sourceId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, resource_name, name)
                VALUES (?, ?, ?, 'AZURE_STORAGE_BLOB', '/subscriptions/x/storageAccounts/a', ?, 'rg', 'a', 'A')
                """, sourceId, organizationId, connectionId, UUID.randomUUID());
        jdbc.update("INSERT INTO kazan.backup_source_containers (organization_id, source_id, name, in_vault_copy) "
                + "VALUES (?, ?, 'docs', TRUE)", organizationId, sourceId);

        assertThatThrownBy(() -> jdbc.update("INSERT INTO kazan.backup_source_containers (organization_id, "
                + "source_id, name, in_vault_copy) VALUES (?, ?, 'docs', FALSE)", organizationId, sourceId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_source_containers_source_id_name_uk");
        jdbc.update("DELETE FROM kazan.backup_sources WHERE id = ?", sourceId);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.backup_source_containers WHERE source_id = ?",
                Long.class, sourceId)).isZero();
    }

    private String runStarter(UUID run) {
        return jdbc.queryForObject("SELECT started_by::text FROM kazan.backup_runs WHERE id = ?", String.class, run);
    }

    private void insertVault(UUID id, String resourceId) {
        jdbc.update("""
                INSERT INTO kazan.backup_vaults (id, organization_id, connection_id, resource_id, subscription_id,
                    resource_group, name)
                VALUES (?, ?, ?, ?, ?, 'rg', 'vault')
                """, id, organizationId, connectionId, resourceId, UUID.randomUUID());
    }
}
