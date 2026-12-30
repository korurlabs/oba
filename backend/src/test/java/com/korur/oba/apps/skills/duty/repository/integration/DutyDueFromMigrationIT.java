package com.korur.oba.apps.skills.duty.repository.integration;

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

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves what the migration that adds the first due day of a duty does to the duties that exist when it runs.
 *
 * Bigger picture:
 * The application only ever sees the migrated schema, so a scratch database is migrated to the version before, seeded
 * with one duty of each status and then migrated on.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 *
 * The scratch database stays at a version before the schema was renamed to skills, so the SQL run on it
 * names the former schema kaya and its enum types.
 */
@DisplayName("Adding the first due day to the duties that exist")
class DutyDueFromMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.321";
    private static final String AFTER = "1.2.322";

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;
    private UUID organizationId;
    private UUID personId;
    private UUID agentUserId;
    private UUID activeDutyId;
    private UUID stoppedDutyId;
    private UUID pausedDutyId;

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
    void seedDuties() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
        organizationId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "org " + organizationId);
        personId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", personId, personId + "@example.test");
        agentUserId = insertAgent();
        activeDutyId = insertDuty(DutyStatus.ACTIVE);
        stoppedDutyId = insertDuty(DutyStatus.STOPPED);
        pausedDutyId = insertDuty(DutyStatus.PAUSED);
    }

    @AfterEach
    void dropScratchDatabase() throws SQLException {
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    private UUID insertAgent() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id, agent_owner_user_id)
                VALUES (?, ?, 'agent', 'AGENT'::shrine_identity_user_kind_enum,
                        'SALES_ENGINEER'::shrine_identity_agent_role_enum,
                        'ROUTINE'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?, ?)
                """, id, id + "@agents.oba.invalid", organizationId, personId);
        return id;
    }

    // Stores a duty in the status with the columns that exist both before and after the migration. The shared
    // fixture writes the current schema, so the rows of this older database are written here.
    private UUID insertDuty(DutyStatus status) {
        UUID repositoryId = jdbc.queryForObject("""
                INSERT INTO kaya.repositories (organization_id, name, remote_url) VALUES (?, 'repository', ?)
                RETURNING id
                """, UUID.class, organizationId, "github.com/example/" + UUID.randomUUID());
        return jdbc.queryForObject("""
                INSERT INTO kaya.duties (organization_id, name, goal, workflow_name, max_runs_per_day, status,
                                         agent_user_id, named_user_id, approver_user_id, repository_id, start_time)
                VALUES (?, 'Sample duty', 'Sample goal', ?, ?, ?::kaya_duty_status_enum, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, organizationId, DutyFixture.WORKFLOW_NAME, DutyFixture.MAX_RUNS_PER_DAY, status.name(),
                agentUserId, personId, personId, repositoryId, DutyFixture.START_TIME);
    }

    private LocalDate currentUtcDay() {
        return jdbc.queryForObject("SELECT (CURRENT_TIMESTAMP AT TIME ZONE 'UTC')::date", LocalDate.class);
    }

    private LocalDate dueDayOf(UUID dutyId) {
        return jdbc.queryForObject("SELECT due_from FROM kaya.duties WHERE id = ?", LocalDate.class, dutyId);
    }

    private String versionAndChangeTimeOf(UUID dutyId) {
        return jdbc.queryForObject("SELECT version || ' ' || updated_at FROM kaya.duties WHERE id = ?",
                String.class, dutyId);
    }

    @Test
    @DisplayName("An active duty is due from the current UTC day of the migration")
    void activeDuty_isDueFromTheDayOfTheMigration() {
        // Arrange: the day is read before and after, because the migration may run across midnight.
        LocalDate dayBefore = currentUtcDay();

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the active duty is due from the day on which the migration ran.
        LocalDate dayAfter = currentUtcDay();
        assertThat(dueDayOf(activeDutyId)).isIn(dayBefore, dayAfter);
    }

    @Test
    @DisplayName("A stopped and a paused duty get no first due day")
    void stoppedAndPausedDuties_getNoDay() {
        // Arrange: the seeded organization has a stopped and a paused duty.

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: neither duty has a first due day.
        assertThat(dueDayOf(stoppedDutyId)).isNull();
        assertThat(dueDayOf(pausedDutyId)).isNull();
    }

    @Test
    @DisplayName("Setting the day of an active duty counts as no change of the duty")
    void activeDuty_keepsItsVersionAndChangeTime() {
        // Arrange: the duty was changed before, so a reset or a raise of the version would show.
        jdbc.update("UPDATE kaya.duties SET version = 4, updated_at = now() - interval '3 days' WHERE id = ?",
                activeDutyId);
        String before = versionAndChangeTimeOf(activeDutyId);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the version and the time of the last change are what they were.
        assertThat(versionAndChangeTimeOf(activeDutyId)).isEqualTo(before);
    }

    @Test
    @DisplayName("An insert that does not name the first due day stores the duty without one, even an active one")
    void insertWithoutTheDay_storesNoDay() {
        // Arrange: the migration has run.
        databases.migrate(scratchName, AFTER);

        // Act: an active duty is stored the way the previous release stores it.
        UUID dutyId = insertDuty(DutyStatus.ACTIVE);

        // Assert: the new duty has no first due day.
        assertThat(dueDayOf(dutyId)).isNull();
    }
}
