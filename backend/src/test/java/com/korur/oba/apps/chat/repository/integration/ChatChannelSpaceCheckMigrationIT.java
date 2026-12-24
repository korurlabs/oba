package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves V1_2_304 on a scratch database: organizations and general channels created after the backfill are placed
 * like the backfill places them, then the space rules are enforced and a second run changes nothing.
 *
 * Bigger picture:
 * The backfill and the check ship in different releases, so whatever an older application created in between must
 * be placed before the check is added, or the migration fails in production.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("V1_2_304 chat channel space check")
class ChatChannelSpaceCheckMigrationIT extends ObaIntegrationTest {

    // The schema after the backfill and before the check.
    private static final String BEFORE = "1.2.303";

    // The migration under test.
    private static final String AFTER = "1.2.304";

    private static final String MIGRATION = "db/migration/V1_2_304__Kazan_Require_Chat_Channel_Space.sql";

    // The template database at BEFORE, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

    // Builds the template database at the schema before the migration.
    @BeforeAll
    static void createTemplate(@Autowired DataSourceProperties dataSource) throws SQLException {
        databases = ScratchDatabases.migratedTo(dataSource, BEFORE);
    }

    // Drops the template database.
    @AfterAll
    static void dropTemplate() throws SQLException {
        // The template exists only when the class set-up got that far.
        if (databases != null) {
            databases.close();
        }
    }

    // Copies the template for one test and connects to the copy.
    @BeforeEach
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
    }

    // Drops the copy of the test.
    @AfterEach
    void dropScratchDatabase() throws SQLException {
        // The copy exists only when the test set-up got that far.
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    // Stores an organization created on the first of January 2025, with its Everyone group.
    private UUID anOrganization(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status, created_at) "
                + "VALUES (?, ?, 'ACTIVE', make_timestamptz(2025, 1, 1, 0, 0, 0, 'UTC'))", id, name);
        jdbc.update("INSERT INTO shrine.organization_groups (organization_id, name, type) "
                + "VALUES (?, 'Everyone', 'EVERYONE')", id);
        return id;
    }

    // Stores a live space of the organization, as the backfill or the application created it.
    private UUID aSpace(UUID organizationId, int position) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, 'Team', ?, ?)",
                id, position, organizationId);
        return id;
    }

    // Stores a channel created on the given day of February 2025, in the given space or none.
    private UUID aChannel(UUID organizationId, UUID spaceId, String purpose, int position, int day) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id, "
                + "space_id, position, created_at) VALUES (?, 'Plans', ?, 'TEXT', "
                + "?::kazan_chat_channel_purpose_enum, 'PUBLIC', ?, ?, ?, make_timestamptz(2025, 2, ?, 0, 0, 0, 'UTC'))",
                id, "plans-" + id, purpose, organizationId, spaceId, position, day);
        return id;
    }

    private Map<String, Object> thePlace(UUID channelId) {
        return jdbc.queryForMap("SELECT space_id, position FROM kazan.chat_channels WHERE id = ?", channelId);
    }

    private List<Map<String, Object>> everyRow() {
        return jdbc.queryForList("SELECT row_to_json(s)::text AS row FROM kazan.chat_spaces s "
                + "UNION ALL SELECT row_to_json(g)::text FROM kazan.chat_space_organization_groups g "
                + "UNION ALL SELECT row_to_json(m)::text FROM kazan.chat_space_members m "
                + "UNION ALL SELECT row_to_json(c)::text FROM kazan.chat_channels c ORDER BY 1");
    }

    @Test
    @DisplayName("A general channel created after the backfill goes to the end of the first live space")
    void lateGeneralChannel_goesToTheEndOfTheFirstSpace() {
        // Arrange: a first and a second space, the first already holding two channels.
        UUID organizationId = anOrganization("First");
        UUID firstSpace = aSpace(organizationId, 0);
        aSpace(organizationId, 1);
        aChannel(organizationId, firstSpace, "GENERAL", 1, 1);
        aChannel(organizationId, firstSpace, "GENERAL", 2, 2);
        UUID later = aChannel(organizationId, null, "GENERAL", 0, 4);
        UUID earlier = aChannel(organizationId, null, "GENERAL", 0, 3);
        UUID updates = aChannel(organizationId, null, "DAILY_UPDATES", 0, 5);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        assertThat(thePlace(earlier)).containsEntry("space_id", firstSpace).containsEntry("position", 3);
        assertThat(thePlace(later)).containsEntry("space_id", firstSpace).containsEntry("position", 4);
        assertThat(thePlace(updates)).containsEntry("space_id", null);
    }

    @Test
    @DisplayName("An organization created after the backfill gets its space with the Everyone group")
    void lateOrganization_getsItsSpaceWithEveryone() {
        // Arrange
        UUID organizationId = anOrganization("Late");
        UUID general = aChannel(organizationId, null, "GENERAL", 0, 1);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        UUID spaceId = jdbc.queryForObject("SELECT id FROM kazan.chat_spaces WHERE organization_id = ? "
                + "AND name = 'Late'", UUID.class, organizationId);
        assertThat(thePlace(general)).containsEntry("space_id", spaceId).containsEntry("position", 1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.chat_space_organization_groups l "
                + "JOIN shrine.organization_groups g ON g.id = l.group_id "
                + "WHERE l.space_id = ? AND g.type = 'EVERYONE'", Long.class, spaceId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A second run changes nothing and the space rules are enforced afterwards")
    void migration_isRerunSafeAndEnforcesTheSpaceRules() throws IOException {
        // Arrange
        UUID organizationId = anOrganization("First");
        UUID spaceId = aSpace(organizationId, 0);
        aChannel(organizationId, null, "GENERAL", 0, 1);
        UUID updates = aChannel(organizationId, null, "DAILY_UPDATES", 0, 2);
        databases.migrate(scratchName, AFTER);
        List<Map<String, Object>> before = everyRow();

        // Act: Flyway applies a version once, so the script is run again by hand.
        jdbc.execute(new String(new ClassPathResource(MIGRATION).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));

        // Assert
        assertThat(everyRow()).isEqualTo(before);
        assertThatThrownBy(() -> aChannel(organizationId, null, "GENERAL", 0, 3))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chat_channels_space_ck");
        assertThatThrownBy(() -> aChannel(organizationId, spaceId, "PULL_REQUESTS", 0, 4))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chat_channels_space_ck");
        UUID spaceGroupId = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_space_groups (id, name, position, space_id, organization_id) "
                + "VALUES (?, 'Teams', 0, ?, ?)", spaceGroupId, spaceId, organizationId);
        assertThatThrownBy(() -> jdbc.update("UPDATE kazan.chat_channels SET space_group_id = ? WHERE id = ?",
                spaceGroupId, updates))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chat_channels_space_group_ck");
    }
}
