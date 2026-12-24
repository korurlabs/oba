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
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves V1_2_291 on a scratch database: a private text channel, soft deleted or not, becomes a group chat that
 * keeps its content and members and is owned by its creator or else its earliest member, a private voice channel
 * is soft deleted without participants or members, public channels lose their member rows while existing
 * conversations keep theirs, a second run changes nothing and PRIVATE is refused afterwards.
 *
 * Bigger picture:
 * The conversion rewrites who owns and reads existing conversations, so it must neither lose messages nor widen
 * the readers of a channel. The schema at 1.2.290 is built once for the class and every test seeds and migrates its
 * own copy (see {@link ScratchDatabases}), so the database the application runs on is never touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("V1_2_291 private channel conversion")
class ChatPrivateChannelConversionMigrationIT extends ObaIntegrationTest {

    // The schema before the conversion.
    private static final String BEFORE = "1.2.290";

    // The migration under test.
    private static final String AFTER = "1.2.291";

    // The script itself, read again for the second run.
    private static final String MIGRATION = "db/migration/V1_2_291__Kazan_Convert_Private_Chat_Channels.sql";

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

    // Stores a channel of the organization named Plans, of the given type and visibility, live or soft deleted.
    private UUID aChannel(String type, String visibility, UUID createdBy, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id, "
                + "created_by_id, deleted) VALUES (?, 'Plans', ?, ?::kazan_chat_channel_type_enum, 'GENERAL', "
                + "?::kazan_chat_channel_visibility_enum, ?, ?, ?)",
                id, "plans-" + id, type, visibility, organizationId, createdBy, deleted);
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

    // Stores a message by the author in the channel, in the thread when one is given.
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

    // Stores a participant connected to the voice channel.
    private void aVoiceParticipant(UUID channelId, UUID userId) {
        jdbc.update("INSERT INTO kazan.chat_voice_participants (id, participant_sid, joined_at, channel_id, "
                + "organization_id, user_id) VALUES (?, 'sid', now(), ?, ?, ?)",
                UUID.randomUUID(), channelId, organizationId, userId);
    }

    // Reads the columns of the channel that the conversion may change.
    private Map<String, Object> theChannel(UUID channelId) {
        return jdbc.queryForMap("SELECT name, slug, visibility::text AS visibility, direct_kind::text AS direct_kind, "
                + "direct_key, created_by_id, deleted, updated_at FROM kazan.chat_channels WHERE id = ?", channelId);
    }

    // Lists the members of the channel, earliest joined first.
    private List<UUID> theMembers(UUID channelId) {
        return jdbc.queryForList("SELECT user_id FROM kazan.chat_channel_members WHERE channel_id = ? "
                + "ORDER BY created_at", UUID.class, channelId);
    }

    // Counts the rows of a kazan table that belong to the channel.
    private long theRows(String table, UUID channelId) {
        return jdbc.queryForObject("SELECT count(*) FROM kazan." + table + " WHERE channel_id = ?", Long.class,
                channelId);
    }

    @Test
    @DisplayName("A private text channel becomes a live group chat with its name and slug")
    void privateTextChannel_becomesAGroupChat() {
        // Arrange: a live private text channel.
        UUID creator = aUser();
        UUID channelId = aChannel("TEXT", "PRIVATE", creator, false);
        aMember(channelId, creator, 1);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel is a group chat without a pair key, still live, with the same name and slug.
        assertThat(theChannel(channelId))
                .containsEntry("visibility", "DIRECT")
                .containsEntry("direct_kind", "GROUP")
                .containsEntry("direct_key", null)
                .containsEntry("name", "Plans")
                .containsEntry("slug", "plans-" + channelId)
                .containsEntry("deleted", false);
    }

    @Test
    @DisplayName("A private text channel keeps every member, in the order they joined")
    void privateTextChannel_keepsItsMembers() {
        // Arrange: a private text channel with two members.
        UUID first = aUser();
        UUID creator = aUser();
        UUID channelId = aChannel("TEXT", "PRIVATE", creator, false);
        aMember(channelId, first, 1);
        aMember(channelId, creator, 2);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: both members are still on the group chat.
        assertThat(theMembers(channelId)).containsExactly(first, creator);
    }

    @Test
    @DisplayName("A private text channel keeps its messages, threads and read positions")
    void privateTextChannel_keepsItsContent() {
        // Arrange: a private text channel with a thread, its reply and a read position in it.
        UUID creator = aUser();
        UUID channelId = aChannel("TEXT", "PRIVATE", creator, false);
        aMember(channelId, creator, 1);
        aThreadWithReadState(channelId, creator);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the root message, the reply, the thread and the read position are all still there.
        assertThat(theRows("chat_messages", channelId)).isEqualTo(2L);
        assertThat(theRows("chat_threads", channelId)).isEqualTo(1L);
        assertThat(theRows("chat_read_states", channelId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A creator who is a member stays the owner of the group chat, also when someone joined earlier")
    void creatorWhoIsAMember_staysTheOwner() {
        // Arrange: a private text channel whose creator joined after another member.
        UUID earliest = aUser();
        UUID creator = aUser();
        UUID channelId = aChannel("TEXT", "PRIVATE", creator, false);
        aMember(channelId, earliest, 1);
        aMember(channelId, creator, 2);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the creator owns the group chat.
        assertThat(theChannel(channelId)).containsEntry("created_by_id", creator);
    }

    @Test
    @DisplayName("A creator who is not a member is replaced by the earliest member")
    void creatorWhoIsNotAMember_isReplacedByTheEarliestMember() {
        // Arrange: a private text channel whose creator left; the earliest member is stored second.
        UUID leftCreator = aUser();
        UUID earliest = aUser();
        UUID later = aUser();
        UUID channelId = aChannel("TEXT", "PRIVATE", leftCreator, false);
        aMember(channelId, later, 2);
        aMember(channelId, earliest, 1);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the earliest member owns the group chat.
        assertThat(theChannel(channelId)).containsEntry("created_by_id", earliest);
    }

    @Test
    @DisplayName("A channel without a creator is owned by its earliest member")
    void channelWithoutCreator_isOwnedByTheEarliestMember() {
        // Arrange: a private text channel whose creator is gone, with one member.
        UUID member = aUser();
        UUID channelId = aChannel("TEXT", "PRIVATE", null, false);
        aMember(channelId, member, 1);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the member owns the group chat.
        assertThat(theChannel(channelId)).containsEntry("created_by_id", member);
    }

    @Test
    @DisplayName("A channel without members becomes a group chat and keeps its creator")
    void channelWithoutMembers_keepsItsCreator() {
        // Arrange: a private text channel nobody is a member of.
        UUID creator = aUser();
        UUID channelId = aChannel("TEXT", "PRIVATE", creator, false);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel is a group chat still owned by its creator.
        assertThat(theChannel(channelId))
                .containsEntry("visibility", "DIRECT")
                .containsEntry("created_by_id", creator);
    }

    @Test
    @DisplayName("A soft deleted private text channel becomes a group chat and stays deleted")
    void softDeletedPrivateTextChannel_becomesADeletedGroupChat() {
        // Arrange: a soft deleted private text channel with one member.
        UUID creator = aUser();
        UUID channelId = aChannel("TEXT", "PRIVATE", creator, true);
        aMember(channelId, creator, 1);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel is a group chat and is still deleted.
        assertThat(theChannel(channelId))
                .containsEntry("visibility", "DIRECT")
                .containsEntry("direct_kind", "GROUP")
                .containsEntry("deleted", true);
    }

    @Test
    @DisplayName("A private voice channel is soft deleted as a public channel")
    void privateVoiceChannel_isSoftDeleted() {
        // Arrange: a live private voice channel.
        UUID user = aUser();
        UUID channelId = aChannel("VOICE", "PRIVATE", user, false);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel is public, not a conversation, and deleted.
        assertThat(theChannel(channelId))
                .containsEntry("visibility", "PUBLIC")
                .containsEntry("direct_kind", null)
                .containsEntry("deleted", true);
    }

    @Test
    @DisplayName("A private voice channel loses its connected participants")
    void privateVoiceChannel_losesItsParticipants() {
        // Arrange: a private voice channel with a connected participant.
        UUID user = aUser();
        UUID channelId = aChannel("VOICE", "PRIVATE", user, false);
        aVoiceParticipant(channelId, user);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: no participant is left on it.
        assertThat(theRows("chat_voice_participants", channelId)).isZero();
    }

    @Test
    @DisplayName("A private voice channel loses its member rows")
    void privateVoiceChannel_losesItsMembers() {
        // Arrange: a private voice channel with one member.
        UUID user = aUser();
        UUID channelId = aChannel("VOICE", "PRIVATE", user, false);
        aMember(channelId, user, 1);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: no member row is left on it.
        assertThat(theMembers(channelId)).isEmpty();
    }

    @Test
    @DisplayName("A public channel loses its member rows and stays live")
    void publicChannel_losesItsMembers() {
        // Arrange: a live public text channel with one member row.
        UUID user = aUser();
        UUID channelId = aChannel("TEXT", "PUBLIC", user, false);
        aMember(channelId, user, 1);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the member row is gone and the channel is still public and live.
        assertThat(theMembers(channelId)).isEmpty();
        assertThat(theChannel(channelId)).containsEntry("visibility", "PUBLIC").containsEntry("deleted", false);
    }

    @Test
    @DisplayName("A public channel keeps its messages")
    void publicChannel_keepsItsMessages() {
        // Arrange: a public text channel with one message.
        UUID user = aUser();
        UUID channelId = aChannel("TEXT", "PUBLIC", user, false);
        aMessage(channelId, null, user);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the message is still there.
        assertThat(theRows("chat_messages", channelId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A public voice channel keeps its connected participants")
    void publicVoiceChannel_keepsItsParticipants() {
        // Arrange: a public voice channel with a connected participant.
        UUID user = aUser();
        UUID channelId = aChannel("VOICE", "PUBLIC", user, false);
        aVoiceParticipant(channelId, user);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the participant is still connected.
        assertThat(theRows("chat_voice_participants", channelId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("An existing group conversation keeps its members and stays unchanged")
    void existingConversation_keepsItsMembers() {
        // Arrange: a group conversation created before the conversion, with two members.
        UUID creator = aUser();
        UUID other = aUser();
        UUID channelId = aGroupConversation(creator);
        aMember(channelId, creator, 1);
        aMember(channelId, other, 2);
        Map<String, Object> conversationBefore = theChannel(channelId);

        // Act: the conversion runs.
        databases.migrate(scratchName, AFTER);

        // Assert: both members are still on it and the conversation itself did not change.
        assertThat(theMembers(channelId)).containsExactly(creator, other);
        assertThat(theChannel(channelId)).isEqualTo(conversationBefore);
    }

    @Test
    @DisplayName("A second run of the script changes nothing")
    void secondRun_changesNothing() throws IOException {
        // Arrange
        // A private text channel with a member and a private voice channel, both converted once.
        UUID user = aUser();
        UUID textChannel = aChannel("TEXT", "PRIVATE", user, false);
        aMember(textChannel, user, 1);
        UUID voiceChannel = aChannel("VOICE", "PRIVATE", user, false);
        databases.migrate(scratchName, AFTER);
        // Their state after the first run, update times included.
        Map<String, Object> textBefore = theChannel(textChannel);
        Map<String, Object> voiceBefore = theChannel(voiceChannel);

        // Act: Flyway applies a version once, so the script is run again by hand.
        jdbc.execute(new String(new ClassPathResource(MIGRATION).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));

        // Assert: both channels and the group chat's member are exactly as after the first run.
        assertThat(theChannel(textChannel)).isEqualTo(textBefore);
        assertThat(theChannel(voiceChannel)).isEqualTo(voiceBefore);
        assertThat(theMembers(textChannel)).containsExactly(user);
    }

    @Test
    @DisplayName("PRIVATE is refused once the conversion has run")
    void afterTheConversion_privateIsRefused() {
        // Arrange: the conversion has run on an organization with one user.
        UUID user = aUser();
        databases.migrate(scratchName, AFTER);

        // Act and Assert: storing a new private channel fails on the visibility check.
        assertThatThrownBy(() -> aChannel("TEXT", "PRIVATE", user, false))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chat_channels_visibility_ck");
    }
}
