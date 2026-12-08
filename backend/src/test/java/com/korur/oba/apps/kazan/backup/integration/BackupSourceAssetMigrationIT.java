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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.sql.SQLException;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves V1_2_192 (backup sources point to compliance assets) on a scratch database: the schema is migrated to
 * 1.2.189, sources and discovered assets as they existed are seeded, and the migration is applied. It checks the
 * backfill (case, system and type match, organization, deleted rows, duplicates), the either-or check, the
 * composite foreign key with its delete rules, and the unique live source per asset.
 *
 * The schema at 1.2.189 is built once for the class and every test migrates its own copy on the server of the
 * application's database (see ScratchDatabases), so the database the application runs on is never touched.
 */
class BackupSourceAssetMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.189";
    private static final String AFTER = "1.2.192";
    private static final String POSTGRESQL = "AZURE_POSTGRESQL_FLEXIBLE";
    private static final String STORAGE = "AZURE_STORAGE_BLOB";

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
        organizationId = insertOrganization();
        connectionId = insertConnection(organizationId);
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

    // ---- seeding helpers (the schema as of 1.2.189) ----

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id, "org " + id);
        return id;
    }

    private UUID insertConnection(UUID organization) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.azure_connections (id, name, tenant_id, client_id, subject, status, organization_id)
                VALUES (?, 'Production', ?, ?, ?, 'CONNECTED'::shrine_azure_connection_status_enum, ?)
                """, id, UUID.randomUUID(), UUID.randomUUID(), "subject-" + id, organization);
        return id;
    }

    private UUID asset(UUID organization, String resourceType, String externalId, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.compliance_assets (id, organization_id, name, category, status, retirement_reason,
                    source, discovery_status, resource_type, external_id, first_seen_at, last_seen_at)
                VALUES (?, ?, ?, 'INFRASTRUCTURE', ?::kazan_compliance_asset_status_enum,
                    CASE WHEN ? = 'RETIRED' THEN 'gone' ELSE NULL END, 'AZURE', 'NEW',
                    ?::kazan_compliance_asset_resource_type_enum, ?, now(), now())
                """, id, organization, "asset " + id, status, status, resourceType, externalId);
        return id;
    }

    private UUID source(String name, String system, String resourceId, boolean deleted, String createdAt) {
        return source(organizationId, connectionId, name, system, resourceId, deleted, createdAt);
    }

    private UUID source(UUID organization, UUID connection, String name, String system, String resourceId,
            boolean deleted, String createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, resource_name, name, deleted, created_at)
                VALUES (?, ?, ?, ?::kazan_backup_system_enum, ?, ?, 'prod', ?, ?, ?, ?::timestamptz)
                """, id, organization, connection, system, resourceId, UUID.randomUUID(), "res-" + name, name, deleted,
                createdAt);
        return id;
    }

    private UUID assetOf(UUID sourceId) {
        return jdbc.queryForObject("SELECT asset_id FROM kazan.backup_sources WHERE id = ?", UUID.class, sourceId);
    }

    private static String postgresId(String name) {
        return "/subscriptions/00000000-0000-0000-0000-000000000001/resourcegroups/prod/providers/"
                + "microsoft.dbforpostgresql/flexibleservers/" + name;
    }

    private static String storageId(String name) {
        return "/subscriptions/00000000-0000-0000-0000-000000000001/resourcegroups/prod/providers/"
                + "microsoft.storage/storageaccounts/" + name;
    }

    // ---- backfill ----

    @Test
    void backfill_linksEverySystemToItsAssetType_ignoringCaseAndSpaces() {
        UUID pgAsset = asset(organizationId, "AZURE_POSTGRESQL_SERVER", postgresId("db1"), "ACTIVE");
        UUID storageAsset = asset(organizationId, "AZURE_STORAGE_ACCOUNT", storageId("st1"), "ACTIVE");
        UUID pg = source("pg", POSTGRESQL, "  " + postgresId("db1").toUpperCase() + " ", false,
                "2026-12-01T00:00:00Z");
        UUID storage = source("storage", STORAGE, storageId("st1").toUpperCase(), false, "2026-12-01T00:00:00Z");

        migrate();

        assertThat(assetOf(pg)).isEqualTo(pgAsset);
        assertThat(assetOf(storage)).isEqualTo(storageAsset);
    }

    @Test
    void backfill_takesAnyAssetStatusAndReviewState_andDeletedSourcesToo() {
        UUID retired = asset(organizationId, "AZURE_POSTGRESQL_SERVER", postgresId("old"), "RETIRED");
        UUID unreviewed = asset(organizationId, "AZURE_STORAGE_ACCOUNT", storageId("fresh"), "ACTIVE");
        UUID deletedPg = source("old", POSTGRESQL, postgresId("old"), true, "2026-12-01T00:00:00Z");
        UUID liveStorage = source("fresh", STORAGE, storageId("fresh"), false, "2026-12-01T00:00:00Z");

        migrate();

        assertThat(assetOf(deletedPg)).isEqualTo(retired);
        assertThat(assetOf(liveStorage)).isEqualTo(unreviewed);
    }

    @Test
    void backfill_leavesUnmatchedSourcesEmpty_whenTypeOrOrganizationDiffers_orNoAssetExists() {
        UUID otherOrganization = insertOrganization();
        asset(organizationId, "AZURE_STORAGE_ACCOUNT", postgresId("db1"), "ACTIVE");
        asset(otherOrganization, "AZURE_POSTGRESQL_SERVER", postgresId("db2"), "ACTIVE");
        UUID wrongType = source("wrong-type", POSTGRESQL, postgresId("db1"), false, "2026-12-01T00:00:00Z");
        UUID wrongOrganization = source("wrong-org", POSTGRESQL, postgresId("db2"), false, "2026-12-01T00:00:00Z");
        UUID missing = source("missing", POSTGRESQL, postgresId("db3"), false, "2026-12-01T00:00:00Z");

        migrate();

        assertThat(assetOf(wrongType)).isNull();
        assertThat(assetOf(wrongOrganization)).isNull();
        assertThat(assetOf(missing)).isNull();
    }

    @Test
    void backfill_givesTwoLiveSourcesOfOneAssetToTheOldest_andKeepsDeletedOnes() {
        UUID shared = asset(organizationId, "AZURE_POSTGRESQL_SERVER", postgresId("db1"), "ACTIVE");
        UUID newer = source("newer", POSTGRESQL, " " + postgresId("db1"), false, "2026-12-02T00:00:00Z");
        UUID older = source("older", POSTGRESQL, postgresId("db1"), false, "2026-12-01T00:00:00Z");
        UUID deleted = source("deleted", POSTGRESQL, postgresId("db1"), true, "2026-11-01T00:00:00Z");

        migrate();

        assertThat(assetOf(older)).isEqualTo(shared);
        assertThat(assetOf(newer)).isNull();
        assertThat(assetOf(deleted)).isEqualTo(shared);
    }

    // ---- check, foreign key and indexes ----

    @Test
    void oldColumns_becomeOptional_butASourceNeedsTheAssetOrAllFour() {
        UUID asset = asset(organizationId, "AZURE_STORAGE_ACCOUNT", storageId("st1"), "ACTIVE");
        migrate();

        assertThatCode(() -> jdbc.update("""
                INSERT INTO kazan.backup_sources (organization_id, connection_id, system, asset_id, name)
                VALUES (?, ?, 'AZURE_STORAGE_BLOB', ?, 'asset only')
                """, organizationId, connectionId, asset)).doesNotThrowAnyException();
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO kazan.backup_sources (organization_id, connection_id, system, name)
                VALUES (?, ?, 'AZURE_STORAGE_BLOB', 'nothing')
                """, organizationId, connectionId)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_sources_asset_or_resource_ck");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO kazan.backup_sources (organization_id, connection_id, system, resource_id, name)
                VALUES (?, ?, 'AZURE_STORAGE_BLOB', '/subscriptions/x', 'partial')
                """, organizationId, connectionId)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_sources_asset_or_resource_ck");
    }

    @Test
    void sourceCannotPointToAnAssetOfAnotherOrganization() {
        UUID otherOrganization = insertOrganization();
        UUID foreign = asset(otherOrganization, "AZURE_STORAGE_ACCOUNT", storageId("st1"), "ACTIVE");
        migrate();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO kazan.backup_sources (organization_id, connection_id, system, asset_id, name)
                VALUES (?, ?, 'AZURE_STORAGE_BLOB', ?, 'foreign')
                """, organizationId, connectionId, foreign)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_sources_asset_id_organization_id_fk");
    }

    @Test
    void assetOfASource_cannotBeDeleted_deletedSourcesIncluded() {
        UUID asset = asset(organizationId, "AZURE_POSTGRESQL_SERVER", postgresId("db1"), "ACTIVE");
        source("pg", POSTGRESQL, postgresId("db1"), true, "2026-12-01T00:00:00Z");
        migrate();

        assertThatThrownBy(() -> jdbc.update("DELETE FROM kazan.compliance_assets WHERE id = ?", asset))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_sources_asset_id_organization_id_fk");
    }

    @Test
    void deletingTheOrganization_removesItsSourcesAndAssetsTogether() {
        asset(organizationId, "AZURE_POSTGRESQL_SERVER", postgresId("db1"), "ACTIVE");
        source("pg", POSTGRESQL, postgresId("db1"), false, "2026-12-01T00:00:00Z");
        migrate();

        assertThatCode(() -> jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId))
                .doesNotThrowAnyException();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.backup_sources WHERE organization_id = ?",
                Long.class, organizationId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ?",
                Long.class, organizationId)).isZero();
    }

    @Test
    void oneLiveSourcePerAsset_butDeletedSourcesMayShareIt() {
        UUID asset = asset(organizationId, "AZURE_POSTGRESQL_SERVER", postgresId("db1"), "ACTIVE");
        source("live", POSTGRESQL, postgresId("db1"), false, "2026-12-01T00:00:00Z");
        migrate();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO kazan.backup_sources (organization_id, connection_id, system, asset_id, name)
                VALUES (?, ?, 'AZURE_POSTGRESQL_FLEXIBLE', ?, 'second')
                """, organizationId, connectionId, asset)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_sources_asset_id_uk");
        assertThatCode(() -> jdbc.update("""
                INSERT INTO kazan.backup_sources (organization_id, connection_id, system, asset_id, name, deleted)
                VALUES (?, ?, 'AZURE_POSTGRESQL_FLEXIBLE', ?, 'gone', TRUE)
                """, organizationId, connectionId, asset)).doesNotThrowAnyException();
    }
}
