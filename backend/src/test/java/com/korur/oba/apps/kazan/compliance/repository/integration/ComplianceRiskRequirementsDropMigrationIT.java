package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves V1_2_216 on a scratch database: the schema is migrated to 1.2.213, a risk with a control and a link in the
 * old requirements table is seeded, and the migration is applied. It checks that the table is gone, that the
 * requirements of the risk are still derived from its controls, and that a requirement only the old table pinned can
 * be deleted again.
 *
 * Bigger picture:
 * The requirements of a risk are derived from its controls, so the old table only duplicated them and held the
 * requirements it linked against deletion. The schema at 1.2.213 is built once for the class and every test migrates
 * its own copy on the server of the application's database (see ScratchDatabases), so the database the application
 * runs on is never touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
@DisplayName("V1_2_216 drop of the risk requirements table")
class ComplianceRiskRequirementsDropMigrationIT extends ObaIntegrationTest {

    // The schema before the table is dropped.
    private static final String BEFORE = "1.2.213";

    // The migration under test.
    private static final String AFTER = "1.2.216";

    // The template database at BEFORE, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

    /**
     * Purpose:
     * Builds the template database at the schema before the migration.
     *
     * Bigger picture:
     * Migrating once per class keeps the tests fast; each test works on its own copy.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     *      * @param dataSource the connection settings of the application's database server
     *      * @throws SQLException if the template cannot be created
     */
    @BeforeAll
    static void createTemplate(@Autowired DataSourceProperties dataSource) throws SQLException {
        databases = ScratchDatabases.migratedTo(dataSource, BEFORE);
    }


    /**
     * Purpose:
     * Drops the template database.
     *
     * Bigger picture:
     * Leaves the database server as the class found it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     *      * @throws SQLException if the template cannot be dropped
     */
    @AfterAll
    static void dropTemplate() throws SQLException {
        // The template exists only when the class set-up got that far.
        if (databases != null) {
            databases.close();
        }
    }


    /**
     * Purpose:
     * Copies the template for one test and connects to the copy.
     *
     * Bigger picture:
     * Each test seeds its own rows, so no test sees another's data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     *      * @throws SQLException if the copy cannot be created
     */
    @BeforeEach
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
    }


    /**
     * Purpose:
     * Drops the copy of the test.
     *
     * Bigger picture:
     * Leaves only the template for the next test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     *      * @throws SQLException if the copy cannot be dropped
     */
    @AfterEach
    void dropScratchDatabase() throws SQLException {
        // The copy exists only when the test set-up got that far.
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }


    /**
     * Purpose:
     * Tells whether the old requirements table of the risks is in the copy.
     *
     * Bigger picture:
     * The migration under test drops that table.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     *      * @return true when the table exists
     */
    private boolean riskRequirementsTableExists() {
        Long count = jdbc.queryForObject("SELECT count(*) FROM information_schema.tables "
                + "WHERE table_schema = 'kazan' AND table_name = 'compliance_risk_requirements'", Long.class);
        return count != null && count > 0;
    }


    /**
     * Purpose:
     * Stores an active organization with one risk.
     *
     * Bigger picture:
     * Every control and risk belongs to an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     *      * @return the ID of the risk
     */
    private UUID aRiskInANewOrganization() {
        UUID organizationId = UUID.randomUUID();
        UUID riskId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", organizationId,
                "org " + organizationId);
        jdbc.update("INSERT INTO kazan.compliance_risks (id, organization_id, number, key, title, owner_id, "
                + "likelihood, impact, treatment, status, approval, deleted) VALUES (?, ?, 1, 'KRSK-1', 'Risk', "
                + "?, 3, 3, 'REDUCTION', 'OPEN', 'DRAFT', false)", riskId, organizationId,
                UUID.randomUUID());
        return riskId;
    }


    /**
     * Purpose:
     * Stores a requirement in a framework of its own.
     *
     * Bigger picture:
     * The old table linked risks to requirements directly.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     *      * @param key the key of the requirement
     *      * @return the ID of the requirement
     */
    private UUID aRequirement(String key) {
        UUID frameworkId = UUID.randomUUID();
        UUID requirementId = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.compliance_frameworks (id, key, name, version, publisher) "
                + "VALUES (?, ?, 'Test framework', '1', 'Test')", frameworkId, "FW-" + key);
        jdbc.update("INSERT INTO kazan.compliance_requirements (id, framework_id, key, code, title, description, "
                + "guidance) VALUES (?, ?, ?, 'R1', 'Requirement', 'd', 'g')", requirementId, frameworkId, key);
        return requirementId;
    }


    /**
     * Purpose:
     * Checks that the migration drops the old requirements table.
     *
     * Bigger picture:
     * The table is dead weight once the requirements are derived from the controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Test
    @DisplayName("The risk requirements table is gone after the migration")
    void migration_dropsTheRiskRequirementsTable() {
        // Arrange
        assertThat(riskRequirementsTableExists()).isTrue();

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        assertThat(riskRequirementsTableExists()).isFalse();
    }


    /**
     * Purpose:
     * Checks that dropping the table loses no requirement of a risk that a control meets.
     *
     * Bigger picture:
     * The requirements are read through the controls of the risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Test
    @DisplayName("The requirements of a risk stay derived from its controls after the table is dropped")
    void migration_keepsTheRequirementsOfARiskDerivedFromItsControls() {
        // Arrange: a risk with a control meeting a requirement, and the same requirement in the old table.
        UUID organizationId = UUID.randomUUID();
        UUID frameworkId = UUID.randomUUID();
        UUID requirementId = UUID.randomUUID();
        UUID controlId = UUID.randomUUID();
        UUID riskId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", organizationId,
                "org " + organizationId);
        jdbc.update("INSERT INTO kazan.compliance_frameworks (id, key, name, version, publisher) "
                + "VALUES (?, 'TEST-FW', 'Test framework', '1', 'Test')", frameworkId);
        jdbc.update("INSERT INTO kazan.compliance_requirements (id, framework_id, key, code, title, description, "
                + "guidance) VALUES (?, ?, 'TEST-FW/R1', 'R1', 'Requirement', 'd', 'g')", requirementId, frameworkId);
        jdbc.update("INSERT INTO kazan.compliance_controls (id, organization_id, name, expected, weight, number, "
                + "key) VALUES (?, ?, 'Control', 'expected', 10, 1, 'KCTL-1')", controlId, organizationId);
        jdbc.update("INSERT INTO kazan.compliance_control_requirements (control_id, requirement_id) VALUES (?, ?)",
                controlId, requirementId);
        jdbc.update("INSERT INTO kazan.compliance_risks (id, organization_id, number, key, title, owner_id, "
                + "likelihood, impact, treatment, status, approval, deleted) VALUES (?, ?, 1, 'KRSK-1', 'Risk', "
                + "?, 3, 3, 'REDUCTION', 'OPEN', 'DRAFT', false)", riskId, organizationId,
                UUID.randomUUID());
        jdbc.update("INSERT INTO kazan.compliance_risk_controls (risk_id, control_id) VALUES (?, ?)", riskId,
                controlId);
        jdbc.update("INSERT INTO kazan.compliance_risk_requirements (risk_id, requirement_id) VALUES (?, ?)", riskId,
                requirementId);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: the requirement is still found through the control of the risk.
        List<UUID> requirements = jdbc.queryForList("SELECT cr.requirement_id FROM kazan.compliance_risk_controls rc "
                + "JOIN kazan.compliance_control_requirements cr ON cr.control_id = rc.control_id "
                + "WHERE rc.risk_id = ?", UUID.class, riskId);
        assertThat(requirements).containsExactly(requirementId);
    }


    /**
     * Purpose:
     * Checks that the requirement of a risk link nothing else backs can be deleted once the table is gone.
     *
     * Bigger picture:
     * The old foreign key to the requirements blocked their deletion; the drop frees them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Test
    @DisplayName("A requirement only the old table pinned can be deleted after the migration")
    void migration_freesARequirementOnlyTheOldTablePinned() {
        // Arrange: a requirement linked to a risk in the old table that no control of the risk meets.
        UUID riskId = aRiskInANewOrganization();
        UUID requirementId = aRequirement("FREE-FW/R1");
        jdbc.update("INSERT INTO kazan.compliance_risk_requirements (risk_id, requirement_id) VALUES (?, ?)", riskId,
                requirementId);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: the foreign key of the old table no longer holds the requirement.
        int deleted = jdbc.update("DELETE FROM kazan.compliance_requirements WHERE id = ?", requirementId);
        assertThat(deleted).isEqualTo(1);
    }
}

