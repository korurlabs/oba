package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves V1_2_291_1 on a scratch database: a PRIVATE channel stored after V1_2_291 is converted to a group chat
 * that keeps its members, once it has run storing a PRIVATE channel fails on chat_channels_visibility_ck, a
 * public channel and a group conversation are still stored, and a second run of the script keeps the refusal.
 *
 * Bigger picture:
 * PostgreSQL cannot drop the PRIVATE value from kazan_chat_channel_visibility_enum, so this check is what
 * keeps a closed channel from coming back next to the group chats V1_2_291 made of them. A pod of the previous
 * release may store a PRIVATE channel during the rollout, after V1_2_291 ran, so the check must not fail on it
 * and the channel must not lose its readers. The schema at
 * 1.2.291 is built once for the class and every test migrates its own copy (see {@link ScratchDatabases}),
 * so the database the application runs on is never touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("V1_2_291_1 private channel refusal")
class ChatPrivateChannelRefusalMigrationIT extends ObaIntegrationTest {

    // The schema after the conversion, before the refusal.
    private static final String BEFORE = "1.2.291";

    // The migration under test.
    private static final String AFTER = "1.2.291.1";

    // The script itself, read again for the second run.
    private static final String MIGRATION = "db/migration/V1_2_291_1__Kazan_Refuse_Private_Chat_Channels.sql";

    // The constraint the migration adds.
    private static final String VISIBILITY_CHECK = "chat_channels_visibility_ck";

    // The template database at BEFORE, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

    // The organization every seeded channel belongs to.
    private UUID organizationId;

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

    // Copies the template for one test, connects to the copy and stores the organization.
    @BeforeEach
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
        organizationId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "org " + organizationId);
    }

    // Drops the copy of the test.
    @AfterEach
    void dropScratchDatabase() throws SQLException {
        // The copy exists only when the test set-up got that far.
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    // Stores a user.
    private UUID aUser() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        return id;
    }

    // Stores a live text channel of the organization named Plans with the given visibility.
    private UUID aChannel(String visibility, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id, "
                + "created_by_id) VALUES (?, 'Plans', ?, 'TEXT', 'GENERAL', "
                + "?::kazan_chat_channel_visibility_enum, ?, ?)",
                id, "plans-" + id, visibility, organizationId, createdBy);
        return id;
    }

    // Stores a live group conversation of the organization, as the application creates one.
    private UUID aGroupConversation(UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, direct_kind, "
                + "organization_id, created_by_id) VALUES (?, 'Team', ?, 'TEXT', 'GENERAL', 'DIRECT', 'GROUP', ?, ?)",
                id, "team-" + id, organizationId, createdBy);
        return id;
    }

    // Stores a member row that joined on the given day of January 2025.
    private void aMember(UUID channelId, UUID userId, int day) {
        jdbc.update("INSERT INTO kazan.chat_channel_members (id, channel_id, user_id, created_at) "
                + "VALUES (?, ?, ?, make_timestamptz(2025, 1, ?, 0, 0, 0, 'UTC'))",
                UUID.randomUUID(), channelId, userId, day);
    }

    // Lists the members of the channel, earliest joined first.
    private List<UUID> theMembers(UUID channelId) {
        return jdbc.queryForList("SELECT user_id FROM kazan.chat_channel_members WHERE channel_id = ? "
                + "ORDER BY created_at", UUID.class, channelId);
    }

    // Reads the stored conversation kind of the channel.
    private String theDirectKind(UUID channelId) {
        return jdbc.queryForObject("SELECT direct_kind::text FROM kazan.chat_channels WHERE id = ?", String.class,
                channelId);
    }

    // Reads the stored visibility of the channel.
    private String theVisibility(UUID channelId) {
        return jdbc.queryForObject("SELECT visibility::text FROM kazan.chat_channels WHERE id = ?", String.class,
                channelId);
    }

    @Test
    @DisplayName("A private text channel stored before the migration becomes a group chat")
    void leftoverPrivateTextChannel_becomesAGroupChat() {
        // Arrange: a private text channel stored after the conversion, as an old pod may do.
        UUID creator = aUser();
        UUID channelId = aChannel("PRIVATE", creator);
        aMember(channelId, creator, 1);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel is a group chat.
        assertThat(theVisibility(channelId)).isEqualTo("DIRECT");
        assertThat(theDirectKind(channelId)).isEqualTo("GROUP");
    }

    @Test
    @DisplayName("A private text channel stored before the migration keeps every member, in the order they joined")
    void leftoverPrivateTextChannel_keepsItsMembers() {
        // Arrange: a private text channel stored after the conversion, with two members.
        UUID first = aUser();
        UUID creator = aUser();
        UUID channelId = aChannel("PRIVATE", creator);
        aMember(channelId, first, 1);
        aMember(channelId, creator, 2);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: both members are still on the group chat.
        assertThat(theMembers(channelId)).containsExactly(first, creator);
    }

    @Test
    @DisplayName("PRIVATE is refused once the migration has converted a private channel stored before it")
    void leftoverPrivateChannel_privateIsRefusedAfterwards() {
        // Arrange: a private text channel stored after the conversion, then the migration runs.
        UUID user = aUser();
        aChannel("PRIVATE", user);
        databases.migrate(scratchName, AFTER);

        // Act and Assert: storing a new private channel fails on the visibility check.
        assertThatThrownBy(() -> aChannel("PRIVATE", user))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(VISIBILITY_CHECK);
    }

    @Test
    @DisplayName("PRIVATE is refused once the migration has run")
    void afterTheMigration_privateIsRefused() {
        // Arrange: the migration has run on an organization with one user.
        UUID user = aUser();
        databases.migrate(scratchName, AFTER);

        // Act and Assert: storing a new private channel fails on the visibility check.
        assertThatThrownBy(() -> aChannel("PRIVATE", user))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(VISIBILITY_CHECK);
    }

    @Test
    @DisplayName("A public channel is still stored once the migration has run")
    void afterTheMigration_publicIsStored() {
        // Arrange: the migration has run on an organization with one user.
        UUID user = aUser();
        databases.migrate(scratchName, AFTER);

        // Act: a public channel is stored.
        UUID channelId = aChannel("PUBLIC", user);

        // Assert: the channel is there and public.
        assertThat(theVisibility(channelId)).isEqualTo("PUBLIC");
    }

    @Test
    @DisplayName("A group conversation is still stored once the migration has run")
    void afterTheMigration_groupConversationIsStored() {
        // Arrange: the migration has run on an organization with one user.
        UUID user = aUser();
        databases.migrate(scratchName, AFTER);

        // Act: a group conversation is stored.
        UUID channelId = aGroupConversation(user);

        // Assert: the conversation is there and direct.
        assertThat(theVisibility(channelId)).isEqualTo("DIRECT");
    }

    @Test
    @DisplayName("A second run of the script keeps refusing PRIVATE")
    void secondRun_keepsRefusingPrivate() throws IOException {
        // Arrange: the migration has run on an organization with one user.
        UUID user = aUser();
        databases.migrate(scratchName, AFTER);

        // Act: Flyway applies a version once, so the script is run again by hand.
        jdbc.execute(new String(new ClassPathResource(MIGRATION).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));

        // Assert: storing a new private channel still fails on the visibility check.
        assertThatThrownBy(() -> aChannel("PRIVATE", user))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(VISIBILITY_CHECK);
    }
}
