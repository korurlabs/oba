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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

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
 * Proves V1_2_292 on a scratch database: every organization gets one space with its Everyone group and its
 * agents, its general channels move into it in creation order, purpose channels and direct conversations stay
 * outside, and a second run changes nothing.
 *
 * Bigger picture:
 * From this migration on a channel is read through its space, so the backfill must neither lose a reader nor
 * add one, and must never put a channel into the space of another organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("V1_2_292 default chat space backfill")
class ChatDefaultSpaceBackfillMigrationIT extends ObaIntegrationTest {

    // The schema before the backfill.
    private static final String BEFORE = "1.2.291";

    // The migration under test.
    private static final String AFTER = "1.2.292";

    private static final String MIGRATION = "db/migration/V1_2_292__Kazan_Backfill_Chat_Spaces.sql";

    // The template database at BEFORE, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

    // Builds the template database at the schema before the migrations.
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

    private UUID aHuman(UUID organizationId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        aMembership(organizationId, id, false);
        return id;
    }

    private UUID anAgent(UUID organizationId, boolean removed) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email, first_name, kind, agent_role, agent_flow, agent_provider, "
                + "agent_organization_id) VALUES (?, ?, ?, 'AGENT', 'CYBERSECURITY_ENGINEER', 'API', 'ANTHROPIC', ?)",
                id, id + "@example.test", "agent-" + id, organizationId);
        aMembership(organizationId, id, removed);
        return id;
    }

    // Stores a membership that started on the second of January 2025.
    private void aMembership(UUID organizationId, UUID userId, boolean removed) {
        jdbc.update("INSERT INTO shrine.organization_members (id, organization_id, user_id, status, deleted, "
                + "created_at) VALUES (?, ?, ?, 'ACTIVE', ?, make_timestamptz(2025, 1, 2, 0, 0, 0, 'UTC'))",
                UUID.randomUUID(), organizationId, userId, removed);
    }

    // Stores a channel created on the given day of February 2025.
    private UUID aChannel(UUID organizationId, String type, String visibility, String purpose, int day,
            boolean deleted) {
        UUID id = UUID.randomUUID();
        String directKind = null;
        // A direct conversation needs its kind.
        if ("DIRECT".equals(visibility)) {
            directKind = "GROUP";
        }
        jdbc.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, direct_kind, "
                + "organization_id, deleted, created_at) VALUES (?, 'Plans', ?, ?::kazan_chat_channel_type_enum, "
                + "?::kazan_chat_channel_purpose_enum, ?::kazan_chat_channel_visibility_enum, "
                + "?::kazan_chat_direct_kind_enum, ?, ?, make_timestamptz(2025, 2, ?, 0, 0, 0, 'UTC'))",
                id, "plans-" + id, type, purpose, visibility, directKind, organizationId, deleted, day);
        return id;
    }

    private UUID theSpace(UUID organizationId) {
        return jdbc.queryForObject("SELECT id FROM kazan.chat_spaces WHERE organization_id = ?", UUID.class,
                organizationId);
    }

    private Map<String, Object> thePlace(UUID channelId) {
        return jdbc.queryForMap("SELECT space_id, space_group_id, position FROM kazan.chat_channels WHERE id = ?",
                channelId);
    }

    private List<UUID> theNamedMembers(UUID spaceId) {
        return jdbc.queryForList("SELECT user_id FROM kazan.chat_space_members WHERE space_id = ?", UUID.class,
                spaceId);
    }

    private List<Map<String, Object>> everyRow() {
        return jdbc.queryForList("SELECT row_to_json(s)::text AS row FROM kazan.chat_spaces s "
                + "UNION ALL SELECT row_to_json(g)::text FROM kazan.chat_space_organization_groups g "
                + "UNION ALL SELECT row_to_json(m)::text FROM kazan.chat_space_members m "
                + "UNION ALL SELECT row_to_json(c)::text FROM kazan.chat_channels c ORDER BY 1");
    }

    @Test
    @DisplayName("Every organization gets one space with its Everyone group and only its agents named")
    void organizations_getOneSpaceWithEveryoneAndAgents() {
        // Arrange: two organizations with a human and an agent each, and an agent that was removed.
        String longName = "n".repeat(100);
        UUID first = anOrganization(longName);
        UUID second = anOrganization("Second");
        aHuman(first);
        aHuman(second);
        UUID firstAgent = anAgent(first, false);
        UUID secondAgent = anAgent(second, false);
        anAgent(first, true);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        assertThat(jdbc.queryForObject("SELECT name FROM kazan.chat_spaces WHERE organization_id = ?",
                String.class, first)).isEqualTo(longName.substring(0, 80));
        assertThat(theNamedMembers(theSpace(first))).containsExactly(firstAgent);
        assertThat(theNamedMembers(theSpace(second))).containsExactly(secondAgent);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.chat_space_organization_groups l "
                + "JOIN kazan.chat_spaces s ON s.id = l.space_id "
                + "JOIN shrine.organization_groups g ON g.id = l.group_id "
                + "JOIN shrine.organizations o ON o.id = s.organization_id "
                + "WHERE g.type = 'EVERYONE' AND g.organization_id = s.organization_id "
                + "AND l.created_at = o.created_at", Long.class)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.chat_space_members "
                + "WHERE created_at = make_timestamptz(2025, 1, 2, 0, 0, 0, 'UTC')", Long.class)).isEqualTo(2L);
    }

    @Test
    @DisplayName("General text and voice channels move in creation order; purpose and direct channels do not")
    void generalChannels_moveIntoTheSpaceOfTheirOrganization() {
        // Arrange
        UUID first = anOrganization("First");
        UUID second = anOrganization("Second");
        UUID voice = aChannel(first, "VOICE", "PUBLIC", "GENERAL", 2, false);
        UUID text = aChannel(first, "TEXT", "PUBLIC", "GENERAL", 1, false);
        UUID deleted = aChannel(first, "TEXT", "PUBLIC", "GENERAL", 3, true);
        UUID updates = aChannel(first, "TEXT", "PUBLIC", "DAILY_UPDATES", 4, false);
        UUID direct = aChannel(first, "TEXT", "DIRECT", "GENERAL", 5, false);
        UUID other = aChannel(second, "TEXT", "PUBLIC", "GENERAL", 6, false);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        UUID space = theSpace(first);
        assertThat(thePlace(text)).containsEntry("space_id", space).containsEntry("position", 1)
                .containsEntry("space_group_id", null);
        assertThat(thePlace(voice)).containsEntry("space_id", space).containsEntry("position", 2);
        assertThat(thePlace(deleted)).containsEntry("space_id", space).containsEntry("position", 3);
        assertThat(thePlace(updates)).containsEntry("space_id", null);
        assertThat(thePlace(direct)).containsEntry("space_id", null);
        assertThat(thePlace(other)).containsEntry("space_id", theSpace(second)).containsEntry("position", 1);
    }

    @Test
    @DisplayName("A second run changes nothing")
    void migration_isRerunSafe() throws IOException {
        // Arrange
        UUID organizationId = anOrganization("First");
        anAgent(organizationId, false);
        aChannel(organizationId, "TEXT", "PUBLIC", "GENERAL", 1, false);
        aChannel(organizationId, "TEXT", "PUBLIC", "DAILY_UPDATES", 2, false);
        databases.migrate(scratchName, AFTER);
        List<Map<String, Object>> before = everyRow();

        // Act: Flyway applies a version once, so the script is run again by hand.
        jdbc.execute(new String(new ClassPathResource(MIGRATION).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));

        // Assert
        assertThat(everyRow()).isEqualTo(before);
    }
}
