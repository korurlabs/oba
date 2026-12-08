package com.korur.oba.shrine.keysequence.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves the data conversion of V1_2_185 (key sequences replace the compliance and vulnerability settings) on a
 * scratch database: the schema is migrated to 1.2.184, settings rows and entities as they existed are seeded, and the
 * migration is applied. It checks that every prefix and counter is copied, that a counter below the highest number in
 * use (a soft deleted vulnerability included) is raised, that an organization with entities but no settings row gets
 * a row with the default prefix, that an organization with neither gets none, and that both old tables are gone.
 *
 * The schema at 1.2.184 is built once for the class and every test migrates its own copy of it (see
 * ScratchDatabases), so the database the application runs on is never touched.
 */
class KeySequenceMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.184";
    private static final String AFTER = "1.2.185";

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;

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

    // ---- seeding helpers (the schema as of 1.2.184) ----

    private UUID organization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id, "org " + id);
        return id;
    }

    private void complianceSettings(UUID organization, String controlPrefix, int controlCounter, String assetPrefix,
                                    int assetCounter, String riskPrefix, int riskCounter, String evidencePrefix,
                                    int evidenceCounter) {
        jdbc.update("""
                INSERT INTO kazan.compliance_settings (organization_id, control_key_prefix, control_key_counter,
                    asset_key_prefix, asset_key_counter, risk_key_prefix, risk_key_counter, evidence_key_prefix,
                    evidence_key_counter)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, organization, controlPrefix, controlCounter, assetPrefix, assetCounter, riskPrefix,
                riskCounter, evidencePrefix, evidenceCounter);
    }

    private void vulnerabilitySettings(UUID organization, String prefix, int counter) {
        jdbc.update("INSERT INTO kazan.vulnerability_settings (organization_id, key_prefix, key_counter) "
                + "VALUES (?, ?, ?)", organization, prefix, counter);
    }

    private void vulnerability(UUID organization, int number, boolean deleted) {
        jdbc.update("""
                INSERT INTO kazan.vulnerabilities (id, organization_id, number, key, title, impact_score, deleted)
                VALUES (?, ?, ?, ?, 'title', 1.0, ?)
                """, UUID.randomUUID(), organization, number, "KVE-" + number, deleted);
    }

    private void policy(UUID organization, int number) {
        jdbc.update("""
                INSERT INTO kazan.compliance_policies (organization_id, number, key, title, owner_role, body)
                VALUES (?, ?, ?, 'title', 'CISO', 'body')
                """, organization, number, "KPOL-" + number);
    }

    private Integer counterOf(UUID organization, String kind) {
        List<Integer> counters = jdbc.queryForList("SELECT counter FROM shrine.key_sequences "
                + "WHERE organization_id = ? AND kind = CAST(? AS shrine_key_sequence_kind_enum)", Integer.class,
                organization, kind);
        if (counters.isEmpty()) {
            return null;
        }
        return counters.get(0);
    }

    private String prefixOf(UUID organization, String kind) {
        return jdbc.queryForObject("SELECT prefix FROM shrine.key_sequences WHERE organization_id = ? "
                + "AND kind = CAST(? AS shrine_key_sequence_kind_enum)", String.class, organization, kind);
    }

    private long rowCount(UUID organization) {
        return jdbc.queryForObject("SELECT count(*) FROM shrine.key_sequences WHERE organization_id = ?",
                Long.class, organization);
    }

    private boolean tableExists(String table) {
        return jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, table);
    }

    // ---- tests ----

    @Test
    void migrate_settingsRows_areCopiedForEveryKindWithPrefixAndCounter() {
        UUID organization = organization();
        complianceSettings(organization, "ISMS", 7, "HW", 8, "RSK", 9, "EVD", 10);
        vulnerabilitySettings(organization, "KSE", 11);

        migrate();

        assertEquals("ISMS", prefixOf(organization, "CONTROL"));
        assertEquals(7, counterOf(organization, "CONTROL"));
        assertEquals("HW", prefixOf(organization, "ASSET"));
        assertEquals(8, counterOf(organization, "ASSET"));
        assertEquals("RSK", prefixOf(organization, "RISK"));
        assertEquals(9, counterOf(organization, "RISK"));
        assertEquals("EVD", prefixOf(organization, "EVIDENCE"));
        assertEquals(10, counterOf(organization, "EVIDENCE"));
        assertEquals("KSE", prefixOf(organization, "VULNERABILITY"));
        assertEquals(11, counterOf(organization, "VULNERABILITY"));
        assertEquals(5, rowCount(organization));
    }

    @Test
    void migrate_counterBelowTheHighestNumberInUse_isRaisedAndSoftDeletedRowsCount() {
        UUID organization = organization();
        vulnerabilitySettings(organization, "KSE", 1);
        vulnerability(organization, 1, false);
        vulnerability(organization, 6, true);

        migrate();

        assertEquals(6, counterOf(organization, "VULNERABILITY"));
        assertEquals("KSE", prefixOf(organization, "VULNERABILITY"));
    }

    @Test
    void migrate_counterAboveTheHighestNumberInUse_isKept() {
        UUID organization = organization();
        vulnerabilitySettings(organization, "KVE", 50);
        vulnerability(organization, 3, false);

        migrate();

        assertEquals(50, counterOf(organization, "VULNERABILITY"));
    }

    @Test
    void migrate_organizationWithEntitiesButNoSettingsRow_getsRowsWithTheDefaultPrefix() {
        UUID organization = organization();
        vulnerability(organization, 4, false);
        policy(organization, 2);

        migrate();

        assertEquals("KVE", prefixOf(organization, "VULNERABILITY"));
        assertEquals(4, counterOf(organization, "VULNERABILITY"));
        assertEquals("KPOL", prefixOf(organization, "POLICY"));
        assertEquals(2, counterOf(organization, "POLICY"));
        assertEquals(2, rowCount(organization));
    }

    @Test
    void migrate_organizationWithNeitherSettingsNorEntities_getsNoRow() {
        UUID organization = organization();

        migrate();

        assertEquals(0, rowCount(organization));
    }

    @Test
    void migrate_bothOldSettingsTables_areDropped() {
        assertTrue(tableExists("kazan.compliance_settings"));
        assertTrue(tableExists("kazan.vulnerability_settings"));

        migrate();

        assertEquals(false, tableExists("kazan.compliance_settings"));
        assertEquals(false, tableExists("kazan.vulnerability_settings"));
    }
}
