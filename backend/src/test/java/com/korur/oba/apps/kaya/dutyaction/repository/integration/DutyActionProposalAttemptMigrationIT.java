package com.korur.oba.apps.kaya.dutyaction.repository.integration;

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

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.duty.support.DutyFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves what the migration that numbers the attempts of a proposed duty action does to the proposals that exist when
 * it runs.
 *
 * Bigger picture:
 * The application only ever sees the migrated schema, so a scratch database is migrated to the version before, seeded
 * with a judged and an unjudged proposal and then migrated on.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@DisplayName("Numbering the attempts of the proposals that exist")
class DutyActionProposalAttemptMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.327";
    private static final String AFTER = "1.2.328";

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;
    private Map<String, Object> unjudgedColumns;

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
    void seedProposals() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
        UUID organizationId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "org " + organizationId);
        UUID userId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", userId, userId + "@example.test");
        UUID dutyId = DutyFixture.insertDuty(jdbc, organizationId, userId, userId);
        UUID runId = DutyFixture.insertRun(jdbc, organizationId, dutyId, userId, userId, AgentRunState.QUEUED);
        unjudgedColumns = DutyActionProposalFixture.sampleColumns(organizationId, dutyId, runId);
        DutyActionProposalFixture.insertProposal(jdbc, unjudgedColumns);
        Map<String, Object> judgedColumns = DutyActionProposalFixture.sampleColumns(organizationId, dutyId, runId);
        judgedColumns.put("fingerprint", "judged-fingerprint");
        UUID judgedId = DutyActionProposalFixture.insertProposal(jdbc, judgedColumns);
        DutyActionVerdictFixture.insertVerdict(jdbc,
                DutyActionVerdictFixture.sampleColumns(organizationId, judgedId, userId));
    }

    @AfterEach
    void dropScratchDatabase() throws SQLException {
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    // Every proposal as one text of all its columns except the attempt, so any other changed value shows.
    private List<String> proposalsWithoutAttempt() {
        return jdbc.queryForList("SELECT (to_jsonb(p) - 'attempt')::text FROM kaya.duty_action_proposals p "
                + "ORDER BY p.fingerprint", String.class);
    }

    @Test
    @DisplayName("A judged and an unjudged proposal become attempt 1 and keep every other value")
    void existingProposals_becomeAttemptOneAndKeepTheirValues() {
        // Arrange: the rows as they are before the migration.
        List<String> rowsBefore = proposalsWithoutAttempt();

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: both rows are the first attempt, and nothing else about them changed.
        assertThat(jdbc.queryForList("SELECT attempt FROM kaya.duty_action_proposals", Integer.class))
                .containsExactly(1, 1);
        assertThat(proposalsWithoutAttempt()).hasSize(2).isEqualTo(rowsBefore);
    }

    @Test
    @DisplayName("An action from before the migration takes no second attempt 1, but takes attempt 2")
    void existingAction_takesOnlyTheNextAttempt() {
        // Arrange: the migration has run.
        databases.migrate(scratchName, AFTER);

        // Act and Assert: the same attempt of the action is refused by the new key.
        assertThatThrownBy(() -> DutyActionProposalFixture.insertAttempt(jdbc, unjudgedColumns, 1))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("duty_action_proposals_duty_id_fingerprint_attempt_uk");

        // Act: the next attempt is stored.
        UUID nextId = DutyActionProposalFixture.insertAttempt(jdbc, unjudgedColumns, 2);

        // Assert: it is on record.
        assertThat(nextId).isNotNull();
    }
}
