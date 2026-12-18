package com.korur.oba.apps.kazan.compliance.repository.integration;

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

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves V1_2_215 on a scratch database: the schema is migrated to 1.2.213, a risk with a control and a link in the
 * old requirements table is seeded, and the migration is applied. It checks that the table is gone and that the
 * requirements of the risk are still derived from its controls.
 *
 * The schema at 1.2.213 is built once for the class and every test migrates its own copy on the server of the
 * application's database (see ScratchDatabases), so the database the application runs on is never touched.
 */
class ComplianceRiskRequirementsDropMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.213";
    private static final String AFTER = "1.2.215";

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

    private boolean riskRequirementsTableExists() {
        Long count = jdbc.queryForObject("SELECT count(*) FROM information_schema.tables "
                + "WHERE table_schema = 'kazan' AND table_name = 'compliance_risk_requirements'", Long.class);
        return count != null && count > 0;
    }

    @Test
    void migration_dropsTheRiskRequirementsTable() {
        assertThat(riskRequirementsTableExists()).isTrue();

        databases.migrate(scratchName, AFTER);

        assertThat(riskRequirementsTableExists()).isFalse();
    }

    @Test
    void migration_keepsTheRequirementsOfARiskDerivedFromItsControls() {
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
        jdbc.update("INSERT INTO kazan.compliance_risks (id, organization_id, number, key, title, owner_role, "
                + "likelihood, impact, treatment, status, approval, deleted) VALUES (?, ?, 1, 'KRSK-1', 'Risk', "
                + "'CISO', 3, 3, 'REDUCTION', 'OPEN', 'DRAFT', false)", riskId, organizationId);
        jdbc.update("INSERT INTO kazan.compliance_risk_controls (risk_id, control_id) VALUES (?, ?)", riskId,
                controlId);
        jdbc.update("INSERT INTO kazan.compliance_risk_requirements (risk_id, requirement_id) VALUES (?, ?)", riskId,
                requirementId);

        databases.migrate(scratchName, AFTER);

        List<UUID> requirements = jdbc.queryForList("SELECT cr.requirement_id FROM kazan.compliance_risk_controls rc "
                + "JOIN kazan.compliance_control_requirements cr ON cr.control_id = rc.control_id "
                + "WHERE rc.risk_id = ?", UUID.class, riskId);
        assertThat(requirements).containsExactly(requirementId);
    }
}
