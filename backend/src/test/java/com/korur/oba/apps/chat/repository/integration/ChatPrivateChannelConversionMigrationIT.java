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
 * Proves V1_2_280 on a scratch database: a private text channel becomes a group chat that keeps its content and
 * members, a private voice channel is soft deleted without participants or members, public channels lose their
 * member rows, PRIVATE is refused afterwards and a second run changes nothing.
 *
 * Bigger picture:
 * The conversion rewrites who owns and reads existing conversations, so it must neither lose messages nor widen
 * the readers of a channel. The schema at 1.2.276 is built once for the class and every test seeds and migrates its
 * own copy (see ScratchDatabases), so the database the application runs on is never touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("V1_2_280 private channel conversion")
class ChatPrivateChannelConversionMigrationIT extends ObaIntegrationTest {

    // The schema before the conversion.
    private static final String BEFORE = "1.2.276";

    // The migration under test.
    private static final String AFTER = "1.2.280";

    private static final String MIGRATION = "db/migration/V1_2_280__Kazan_Convert_Private_Chat_Channels.sql";

    // The template database at BEFORE, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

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

    private UUID aUser() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        return id;
    }

    private UUID aChannel(String type, String visibility, UUID createdBy, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id, "
                + "created_by_id, deleted) VALUES (?, 'Plans', ?, ?::kazan_chat_channel_type_enum, 'GENERAL', "
                + "?::kazan_chat_channel_visibility_enum, ?, ?, ?)",
                id, "plans-" + id, type, visibility, organizationId, createdBy, deleted);
        return id;
    }

    // Stores a member row that joined on the given day of January 2025.
    private void aMember(UUID channelId, UUID userId, int day) {
        jdbc.update("INSERT INTO kazan.chat_channel_members (id, channel_id, user_id, created_at) "
                + "VALUES (?, ?, ?, make_timestamptz(2025, 1, ?, 0, 0, 0, 'UTC'))",
                UUID.randomUUID(), channelId, userId, day);
    }

    private UUID aMessage(UUID channelId, UUID threadId, UUID authorId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_messages (id, content, channel_id, organization_id, thread_id, author_id) "
                + "VALUES (?, 'hello', ?, ?, ?, ?)", id, channelId, organizationId, threadId, authorId);
        return id;
    }

    // Stores a thread on a new root message of the channel, with one reply and a read position in it.
    private void aThreadWithReadState(UUID channelId, UUID userId) {
        UUID rootMessageId = aMessage(channelId, null, userId);
        UUID threadId = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_threads (id, title, root_message_id, last_message_at, channel_id, "
                + "organization_id, created_by_id) VALUES (?, 'Thread', ?, now(), ?, ?, ?)",
                threadId, rootMessageId, channelId, organizationId, userId);
        aMessage(channelId, threadId, userId);
        jdbc.update("INSERT INTO kazan.chat_read_states (id, last_read_at, user_id, channel_id, organization_id, "
                + "thread_id) VALUES (?, now(), ?, ?, ?, ?)",
                UUID.randomUUID(), userId, channelId, organizationId, threadId);
    }

    private void aVoiceParticipant(UUID channelId, UUID userId) {
        jdbc.update("INSERT INTO kazan.chat_voice_participants (id, participant_sid, joined_at, channel_id, "
                + "organization_id, user_id) VALUES (?, 'sid', now(), ?, ?, ?)",
                UUID.randomUUID(), channelId, organizationId, userId);
    }

    private Map<String, Object> theChannel(UUID channelId) {
        return jdbc.queryForMap("SELECT name, slug, visibility::text AS visibility, direct_kind::text AS direct_kind, "
                + "direct_key, created_by_id, deleted, updated_at FROM kazan.chat_channels WHERE id = ?", channelId);
    }

    private List<UUID> theMembers(UUID channelId) {
        return jdbc.queryForList("SELECT user_id FROM kazan.chat_channel_members WHERE channel_id = ? "
                + "ORDER BY created_at", UUID.class, channelId);
    }

    private long theRows(String table, UUID channelId) {
        return jdbc.queryForObject("SELECT count(*) FROM kazan." + table + " WHERE channel_id = ?", Long.class,
                channelId);
    }

    @Test
    @DisplayName("A private text channel becomes a group chat that keeps its members and content")
    void privateTextChannel_becomesAGroupChat() {
        // Arrange: a creator who is a member, with a thread, its reply and a read position.
        UUID first = aUser();
        UUID creator = aUser();
        UUID channelId = aChannel("TEXT", "PRIVATE", creator, false);
        aMember(channelId, first, 1);
        aMember(channelId, creator, 2);
        aThreadWithReadState(channelId, creator);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        assertThat(theChannel(channelId))
                .containsEntry("visibility", "DIRECT")
                .containsEntry("direct_kind", "GROUP")
                .containsEntry("direct_key", null)
                .containsEntry("name", "Plans")
                .containsEntry("slug", "plans-" + channelId)
                .containsEntry("created_by_id", creator)
                .containsEntry("deleted", false);
        assertThat(theMembers(channelId)).containsExactly(first, creator);
        assertThat(theRows("chat_messages", channelId)).isEqualTo(2L);
        assertThat(theRows("chat_threads", channelId)).isEqualTo(1L);
        assertThat(theRows("chat_read_states", channelId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A creator who is not a member, or is missing, is replaced by the earliest member")
    void groupOwner_isTheEarliestMemberWhenTheCreatorIsNotOne() {
        // Arrange: a soft deleted channel whose creator left, one without a creator and one without members.
        UUID leftCreator = aUser();
        UUID earliest = aUser();
        UUID later = aUser();
        UUID deletedChannel = aChannel("TEXT", "PRIVATE", leftCreator, true);
        aMember(deletedChannel, later, 2);
        aMember(deletedChannel, earliest, 1);
        UUID withoutCreator = aChannel("TEXT", "PRIVATE", null, false);
        aMember(withoutCreator, later, 1);
        UUID withoutMembers = aChannel("TEXT", "PRIVATE", leftCreator, false);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        assertThat(theChannel(deletedChannel))
                .containsEntry("visibility", "DIRECT")
                .containsEntry("created_by_id", earliest)
                .containsEntry("deleted", true);
        assertThat(theChannel(withoutCreator)).containsEntry("created_by_id", later);
        assertThat(theChannel(withoutMembers))
                .containsEntry("visibility", "DIRECT")
                .containsEntry("created_by_id", leftCreator);
    }

    @Test
    @DisplayName("A private voice channel is soft deleted and public channels lose their member rows")
    void voiceAndPublicChannels_loseParticipantsAndMembers() {
        // Arrange
        UUID user = aUser();
        UUID privateVoice = aChannel("VOICE", "PRIVATE", user, false);
        aMember(privateVoice, user, 1);
        aVoiceParticipant(privateVoice, user);
        UUID publicText = aChannel("TEXT", "PUBLIC", user, false);
        aMember(publicText, user, 1);
        aMessage(publicText, null, user);
        UUID publicVoice = aChannel("VOICE", "PUBLIC", user, false);
        aVoiceParticipant(publicVoice, user);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        assertThat(theChannel(privateVoice))
                .containsEntry("visibility", "PUBLIC")
                .containsEntry("direct_kind", null)
                .containsEntry("deleted", true);
        assertThat(theMembers(privateVoice)).isEmpty();
        assertThat(theRows("chat_voice_participants", privateVoice)).isZero();
        assertThat(theChannel(publicText)).containsEntry("visibility", "PUBLIC").containsEntry("deleted", false);
        assertThat(theMembers(publicText)).isEmpty();
        assertThat(theRows("chat_messages", publicText)).isEqualTo(1L);
        assertThat(theRows("chat_voice_participants", publicVoice)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A second run changes nothing and PRIVATE is refused afterwards")
    void migration_isRerunSafeAndRefusesPrivate() throws IOException {
        // Arrange
        UUID user = aUser();
        UUID textChannel = aChannel("TEXT", "PRIVATE", user, false);
        aMember(textChannel, user, 1);
        UUID voiceChannel = aChannel("VOICE", "PRIVATE", user, false);
        databases.migrate(scratchName, AFTER);
        Map<String, Object> textBefore = theChannel(textChannel);
        Map<String, Object> voiceBefore = theChannel(voiceChannel);

        // Act: Flyway applies a version once, so the script is run again by hand.
        jdbc.execute(new String(new ClassPathResource(MIGRATION).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));

        // Assert
        assertThat(theChannel(textChannel)).isEqualTo(textBefore);
        assertThat(theChannel(voiceChannel)).isEqualTo(voiceBefore);
        assertThat(theMembers(textChannel)).containsExactly(user);
        assertThatThrownBy(() -> aChannel("TEXT", "PRIVATE", user, false))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chat_channels_visibility_ck");
    }
}
