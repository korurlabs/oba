package com.korur.oba.apps.kazan.compliance.repository.integration;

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
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves the data conversion of V1_2_193 (risk to control links) on a scratch database: the schema is migrated to
 * 1.2.189, risks linked to requirements are seeded, and the migration is applied. It checks that every requirement
 * link becomes a link to each control of the same organization that meets the requirement, that nothing is
 * duplicated or crosses organizations, that the old table is untouched and that the delete rules hold.
 *
 * The schema at 1.2.189 is built once for the class and every test migrates its own copy on the server of the
 * application's database (see ScratchDatabases), so the database the application runs on is never touched.
 */
class ComplianceRiskControlsMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.189";
    private static final String AFTER = "1.2.193";

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;
    private UUID organizationId;
    private UUID otherOrganizationId;
    private UUID frameworkId;
    private int controlNumber;
    private int riskNumber;
    private int requirementNumber;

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
        otherOrganizationId = insertOrganization();
        frameworkId = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.compliance_frameworks (id, key, name, version, publisher) "
                + "VALUES (?, ?, 'Test framework', '1', 'Test')", frameworkId, "TEST-FW");
        controlNumber = 0;
        riskNumber = 0;
        requirementNumber = 0;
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
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id,
                "org " + id);
        return id;
    }

    private UUID requirement() {
        UUID id = UUID.randomUUID();
        requirementNumber++;
        jdbc.update("INSERT INTO kazan.compliance_requirements (id, framework_id, key, code, title, description, "
                + "guidance) VALUES (?, ?, ?, ?, 'Requirement', 'd', 'g')", id, frameworkId,
                "TEST-FW/R" + requirementNumber, "R" + requirementNumber);
        return id;
    }

    private UUID control(UUID organization, UUID... requirements) {
        UUID id = UUID.randomUUID();
        controlNumber++;
        int number = numberIn(organization, controlNumber);
        jdbc.update("INSERT INTO kazan.compliance_controls (id, organization_id, name, expected, weight, number, "
                + "key) VALUES (?, ?, ?, 'expected', 10, ?, ?)", id, organization, "Control " + id, number,
                "KCTL-" + number);
        for (UUID requirement : requirements) {
            jdbc.update("INSERT INTO kazan.compliance_control_requirements (control_id, requirement_id) "
                    + "VALUES (?, ?)", id, requirement);
        }
        return id;
    }

    private UUID risk(UUID organization, boolean deleted, UUID... requirements) {
        UUID id = UUID.randomUUID();
        riskNumber++;
        int number = numberIn(organization, riskNumber);
        jdbc.update("INSERT INTO kazan.compliance_risks (id, organization_id, number, key, title, owner_role, "
                + "likelihood, impact, treatment, status, approval, deleted) VALUES (?, ?, ?, ?, 'Risk', 'CISO', 3, "
                + "3, 'REDUCTION', 'OPEN', 'DRAFT', ?)", id, organization, number, "KRSK-" + number, deleted);
        for (UUID requirement : requirements) {
            jdbc.update("INSERT INTO kazan.compliance_risk_requirements (risk_id, requirement_id) VALUES (?, ?)",
                    id, requirement);
        }
        return id;
    }

    /*
     * Keys are short like the real ones (the key columns hold 32 characters), and the other organization counts
     * from 1001 so the two never share a number.
     */
    private int numberIn(UUID organization, int sequence) {
        if (organization.equals(organizationId)) {
            return sequence;
        }
        return sequence + 1000;
    }

    private List<UUID> controlsOf(UUID risk) {
        return jdbc.queryForList("SELECT control_id FROM kazan.compliance_risk_controls WHERE risk_id = ?",
                UUID.class, risk);
    }

    @Test
    void requirementLink_becomesALinkToEveryControlOfTheOrganizationMeetingIt() {
        UUID requirement = requirement();
        UUID otherRequirement = requirement();
        UUID first = control(organizationId, requirement);
        UUID second = control(organizationId, requirement, otherRequirement);
        control(organizationId, otherRequirement);
        UUID risk = risk(organizationId, false, requirement);

        migrate();

        assertThat(controlsOf(risk)).containsExactlyInAnyOrder(first, second);
    }

    @Test
    void controlOfAnotherOrganization_isNotLinked() {
        UUID requirement = requirement();
        UUID own = control(organizationId, requirement);
        control(otherOrganizationId, requirement);
        UUID risk = risk(organizationId, false, requirement);

        migrate();

        assertThat(controlsOf(risk)).containsExactly(own);
    }

    @Test
    void controlReachedThroughTwoRequirements_isLinkedOnce_andSharedControlsServeEveryRisk() {
        UUID first = requirement();
        UUID second = requirement();
        UUID shared = control(organizationId, first, second);
        UUID riskA = risk(organizationId, false, first, second);
        UUID riskB = risk(organizationId, false, first);

        migrate();

        assertThat(controlsOf(riskA)).containsExactly(shared);
        assertThat(controlsOf(riskB)).containsExactly(shared);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_risk_controls", Long.class))
                .isEqualTo(2L);
    }

    @Test
    void softDeletedRisk_keepsItsLinks() {
        UUID requirement = requirement();
        UUID control = control(organizationId, requirement);
        UUID risk = risk(organizationId, true, requirement);

        migrate();

        assertThat(controlsOf(risk)).containsExactly(control);
    }

    @Test
    void requirementWithoutAControl_addsNothing_andRequirementLinksStayUntouched() {
        UUID requirement = requirement();
        UUID covered = requirement();
        control(otherOrganizationId, requirement);
        control(organizationId, covered);
        UUID risk = risk(organizationId, false, requirement);

        migrate();

        assertThat(controlsOf(risk)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_risk_requirements WHERE risk_id = ?",
                Long.class, risk)).isEqualTo(1L);
    }

    @Test
    void pairIsUnique_andDeletingAControlOrARiskDeletesItsLinks() {
        UUID requirement = requirement();
        UUID control = control(organizationId, requirement);
        UUID otherControl = control(organizationId, requirement);
        UUID risk = risk(organizationId, false, requirement);
        migrate();

        assertThatThrownBy(() -> jdbc.update("INSERT INTO kazan.compliance_risk_controls (risk_id, control_id) "
                + "VALUES (?, ?)", risk, control)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_risk_controls_pk");

        jdbc.update("DELETE FROM kazan.compliance_controls WHERE id = ?", control);
        assertThat(controlsOf(risk)).containsExactly(otherControl);

        jdbc.update("DELETE FROM kazan.compliance_risks WHERE id = ?", risk);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_risk_controls", Long.class)).isZero();
    }

    @Test
    void linkToAnUnknownControlOrRisk_isRefused() {
        UUID requirement = requirement();
        UUID control = control(organizationId, requirement);
        UUID risk = risk(organizationId, false, requirement);
        migrate();

        assertThatThrownBy(() -> jdbc.update("INSERT INTO kazan.compliance_risk_controls (risk_id, control_id) "
                + "VALUES (?, ?)", risk, UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_risk_controls_control_id_fk");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO kazan.compliance_risk_controls (risk_id, control_id) "
                + "VALUES (?, ?)", UUID.randomUUID(), control)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_risk_controls_risk_id_fk");
    }
}
