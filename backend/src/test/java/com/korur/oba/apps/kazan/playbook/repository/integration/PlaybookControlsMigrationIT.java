package com.korur.oba.apps.kazan.playbook.repository.integration;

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
 * Proves the join table of V1_2_211 on a scratch database: the table, its key, its foreign keys and its reverse
 * index exist under their names, a pair links once, an unknown side is refused, and deleting a control or a
 * playbook row deletes only its links.
 *
 * Bigger picture:
 * A playbook names the controls it implements; its assets are derived from its runbooks. The schema at 1.2.210
 * is built once for the class and every test migrates its own copy on the server of the application's
 * database (see ScratchDatabases), so the database the application runs on is never touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@DisplayName("V1_2_211 playbook controls")
class PlaybookControlsMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.210";
    private static final String AFTER = "1.2.211";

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

    private UUID insertPlaybook(int number) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.playbooks (id, organization_id, number, key, title) VALUES (?, ?, ?, ?, ?)",
                id, organizationId, number, "KPBK-" + number, "Database outage");
        return id;
    }

    private UUID insertControl(int number) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.compliance_controls (id, organization_id, name, expected, weight, number, "
                + "key) VALUES (?, ?, ?, 'expected', 10, ?, ?)", id, organizationId, "Control " + number, number,
                "KCTL-" + number);
        return id;
    }

    private void linkControl(UUID playbookId, UUID controlId) {
        jdbc.update("INSERT INTO kazan.playbook_controls (playbook_id, control_id) VALUES (?, ?)", playbookId,
                controlId);
    }

    /**
     * The join table has its key, its two foreign keys and its reverse index under their names, and no asset
     * table exists for playbooks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("The key, foreign keys and reverse index exist under their names, and a playbook has no asset table")
    void migration_createsTheKeysAndIndex() {
        // Arrange: the schema after the migration.
        // Act: read the constraint and index names of the table, and look for a playbook asset table.
        List<String> constraints = jdbc.queryForList("SELECT conname FROM pg_constraint WHERE conrelid = "
                + "'kazan.playbook_controls'::regclass", String.class);
        List<String> indexes = jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'kazan' "
                + "AND tablename = 'playbook_controls'", String.class);
        Long assetTables = jdbc.queryForObject("SELECT count(*) FROM information_schema.tables "
                + "WHERE table_schema = 'kazan' AND table_name = 'playbook_assets'", Long.class);

        // Assert: the three constraints and the control index are there, and assets stay derived.
        assertThat(constraints).containsExactlyInAnyOrder("playbook_controls_pk", "playbook_controls_playbook_id_fk",
                "playbook_controls_control_id_fk");
        assertThat(indexes).contains("playbook_controls_control_id_idx");
        assertThat(assetTables).isZero();
    }

    /**
     * A pair links once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A pair links once")
    void samePairTwice_isRefused() {
        // Arrange: a playbook already linked to a control.
        UUID playbookId = insertPlaybook(1);
        UUID controlId = insertControl(1);
        linkControl(playbookId, controlId);

        // Act and Assert: the same pair again breaks the primary key.
        assertThatThrownBy(() -> linkControl(playbookId, controlId))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("playbook_controls_pk");
    }

    /**
     * A link to an unknown control or playbook is refused by the foreign key on that side.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A link to an unknown control or playbook is refused")
    void unknownSide_isRefused() {
        // Arrange: one real playbook and one real control.
        UUID playbookId = insertPlaybook(1);
        UUID controlId = insertControl(1);

        // Act and Assert: each foreign key refuses an unknown ID on its side.
        assertThatThrownBy(() -> linkControl(playbookId, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("playbook_controls_control_id_fk");
        assertThatThrownBy(() -> linkControl(UUID.randomUUID(), controlId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("playbook_controls_playbook_id_fk");
    }

    /**
     * Deleting a control deletes its links, and deleting a playbook row deletes its links but keeps the control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("Deleting a control or a playbook row deletes only its links")
    void deletingEitherSide_deletesItsLinks() {
        // Arrange: a playbook linked to two controls.
        UUID playbookId = insertPlaybook(1);
        UUID doomedControl = insertControl(1);
        UUID keptControl = insertControl(2);
        linkControl(playbookId, doomedControl);
        linkControl(playbookId, keptControl);

        // Act: the first control is deleted.
        jdbc.update("DELETE FROM kazan.compliance_controls WHERE id = ?", doomedControl);

        // Assert: only the link to the kept control is left.
        assertThat(jdbc.queryForList("SELECT control_id FROM kazan.playbook_controls WHERE playbook_id = ?",
                UUID.class, playbookId)).containsExactly(keptControl);

        // Act: the playbook row is deleted.
        jdbc.update("DELETE FROM kazan.playbooks WHERE id = ?", playbookId);

        // Assert: no link is left and the kept control still exists.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.playbook_controls", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_controls WHERE id = ?", Long.class,
                keptControl)).isEqualTo(1L);
    }
}
