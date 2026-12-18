package com.korur.oba.apps.kazan.runbook.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves the two join tables of V1_2_210 on a scratch database: each table, its key, its foreign keys and its
 * reverse index exist under their names, a pair links once, an unknown side is refused, and deleting a control,
 * an asset or a runbook row deletes only its links.
 *
 * Bigger picture:
 * A runbook names the controls it implements and the assets it acts on. The schema
 * at 1.2.209 is built once for the class and every test migrates its own copy on the server of the application's
 * database (see ScratchDatabases), so the database the application runs on is never touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@DisplayName("V1_2_210 runbook controls and assets")
class RunbookLinksMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.209";
    private static final String AFTER = "1.2.210";

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;
    private UUID organizationId;

    /**
     * Builds the schema before the migration once for the class.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param dataSource the application's database, whose server holds the scratch databases
     * @throws SQLException if the template cannot be built
     */
    @BeforeAll
    static void createTemplate(@Autowired DataSourceProperties dataSource) throws SQLException {
        databases = ScratchDatabases.migratedTo(dataSource, BEFORE);
    }

    /**
     * Drops the template after the class.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws SQLException if the template cannot be dropped
     */
    @AfterAll
    static void dropTemplate() throws SQLException {
        if (databases != null) {
            databases.close();
        }
    }

    /**
     * Copies the template, adds an organization and runs the migration on the copy.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws SQLException if the copy cannot be made
     */
    @BeforeEach
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
        organizationId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", organizationId,
                "org " + organizationId);
        databases.migrate(scratchName, AFTER);
    }

    /**
     * Drops the copy after each test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws SQLException if the copy cannot be dropped
     */
    @AfterEach
    void dropScratchDatabase() throws SQLException {
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    private UUID insertRunbook(int number) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.runbooks (id, organization_id, number, key, title) VALUES (?, ?, ?, ?, ?)",
                id, organizationId, number, "KRBK-" + number, "Backup restore");
        return id;
    }

    private UUID insertControl(int number) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.compliance_controls (id, organization_id, name, expected, weight, number, "
                + "key) VALUES (?, ?, ?, 'expected', 10, ?, ?)", id, organizationId, "Control " + number, number,
                "KCTL-" + number);
        return id;
    }

    private UUID insertAsset() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.compliance_assets (id, organization_id, name, category, source, "
                + "discovery_status, resource_type, external_id, first_seen_at, last_seen_at) "
                + "VALUES (?, ?, 'oba', 'SOFTWARE', 'GITHUB', 'NEW', 'GITHUB_REPOSITORY', ?, now(), now())",
                id, organizationId, id.toString());
        return id;
    }

    private List<String> constraintsOf(String table) {
        return jdbc.queryForList("SELECT conname FROM pg_constraint WHERE conrelid = ?::regclass", String.class,
                "kazan." + table);
    }

    private List<String> indexesOf(String table) {
        return jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'kazan' AND tablename = ?",
                String.class, table);
    }

    private void linkControl(UUID runbookId, UUID controlId) {
        jdbc.update("INSERT INTO kazan.runbook_controls (runbook_id, control_id) VALUES (?, ?)", runbookId,
                controlId);
    }

    private void linkAsset(UUID runbookId, UUID assetId) {
        jdbc.update("INSERT INTO kazan.runbook_assets (runbook_id, asset_id) VALUES (?, ?)", runbookId, assetId);
    }

    /**
     * Each join table has its key, its two foreign keys and its reverse index under their names.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("The keys, foreign keys and reverse indexes of both tables exist under their names")
    void migration_createsTheKeysAndIndexes() {
        // Arrange: the schema after the migration.
        // Act: read the constraint names of both tables.
        List<String> runbookControls = constraintsOf("runbook_controls");
        List<String> runbookAssets = constraintsOf("runbook_assets");

        // Assert: every constraint and reverse index is there.
        assertThat(runbookControls).containsExactlyInAnyOrder("runbook_controls_pk",
                "runbook_controls_runbook_id_fk", "runbook_controls_control_id_fk");
        assertThat(runbookAssets).containsExactlyInAnyOrder("runbook_assets_pk", "runbook_assets_runbook_id_fk",
                "runbook_assets_asset_id_fk");
        assertThat(indexesOf("runbook_controls")).contains("runbook_controls_control_id_idx");
        assertThat(indexesOf("runbook_assets")).contains("runbook_assets_asset_id_idx");
    }

    /**
     * A pair links once in each table.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A pair links once in each table")
    void samePairTwice_isRefused() {
        // Arrange: a runbook already linked to a control and an asset.
        UUID runbookId = insertRunbook(1);
        UUID controlId = insertControl(1);
        UUID assetId = insertAsset();
        linkControl(runbookId, controlId);
        linkAsset(runbookId, assetId);

        // Act and Assert: the same pair again breaks the primary key of each table.
        assertThatThrownBy(() -> linkControl(runbookId, controlId))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("runbook_controls_pk");
        assertThatThrownBy(() -> linkAsset(runbookId, assetId))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("runbook_assets_pk");
    }

    /**
     * A link to an unknown control, asset or runbook is refused by the foreign key on that side.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A link to an unknown control, asset or runbook is refused")
    void unknownSide_isRefused() {
        // Arrange: one real runbook, control and asset.
        UUID runbookId = insertRunbook(1);
        UUID controlId = insertControl(1);
        UUID assetId = insertAsset();

        // Act and Assert: each foreign key refuses an unknown ID on its side.
        assertThatThrownBy(() -> linkControl(runbookId, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("runbook_controls_control_id_fk");
        assertThatThrownBy(() -> linkControl(UUID.randomUUID(), controlId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("runbook_controls_runbook_id_fk");
        assertThatThrownBy(() -> linkAsset(runbookId, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("runbook_assets_asset_id_fk");
        assertThatThrownBy(() -> linkAsset(UUID.randomUUID(), assetId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("runbook_assets_runbook_id_fk");
    }

    /**
     * Deleting a control or an asset deletes its links, and the runbook keeps its other links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("Deleting a control or an asset deletes its links and keeps the other links")
    void deletingAControlOrAsset_deletesItsLinks() {
        // Arrange: a runbook linked to two controls and two assets.
        UUID runbookId = insertRunbook(1);
        UUID doomedControl = insertControl(1);
        UUID keptControl = insertControl(2);
        UUID doomedAsset = insertAsset();
        UUID keptAsset = insertAsset();
        linkControl(runbookId, doomedControl);
        linkControl(runbookId, keptControl);
        linkAsset(runbookId, doomedAsset);
        linkAsset(runbookId, keptAsset);

        // Act: the first control and the first asset are deleted.
        jdbc.update("DELETE FROM kazan.compliance_controls WHERE id = ?", doomedControl);
        jdbc.update("DELETE FROM kazan.compliance_assets WHERE id = ?", doomedAsset);

        // Assert: only the links to the kept control and asset are left.
        assertThat(jdbc.queryForList("SELECT control_id FROM kazan.runbook_controls WHERE runbook_id = ?",
                UUID.class, runbookId)).containsExactly(keptControl);
        assertThat(jdbc.queryForList("SELECT asset_id FROM kazan.runbook_assets WHERE runbook_id = ?",
                UUID.class, runbookId)).containsExactly(keptAsset);
    }

    /**
     * Deleting a runbook row deletes its links and keeps the control and the asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("Deleting a runbook row deletes its links and keeps the control and asset")
    void deletingARunbook_deletesItsLinks() {
        // Arrange: a runbook linked to one control and one asset.
        UUID runbookId = insertRunbook(1);
        UUID controlId = insertControl(1);
        UUID assetId = insertAsset();
        linkControl(runbookId, controlId);
        linkAsset(runbookId, assetId);

        // Act: the runbook row is deleted.
        jdbc.update("DELETE FROM kazan.runbooks WHERE id = ?", runbookId);

        // Assert: no link is left, and the control and the asset still exist.
        long links = jdbc.queryForObject("SELECT (SELECT count(*) FROM kazan.runbook_controls) "
                + "+ (SELECT count(*) FROM kazan.runbook_assets)", Long.class);
        assertThat(links).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_controls WHERE id = ?", Long.class,
                controlId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?", Long.class,
                assetId)).isEqualTo(1L);
    }
}
