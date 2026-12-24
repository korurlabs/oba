package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.projection.ChatUnreadCountProjection;
import com.korur.oba.apps.chat.mock_data.ChatSpaceSeeds;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the unread counts query against the Flyway-migrated PostgreSQL schema, for which channels a
 * reader gets a row: every public channel, and the direct messages and group chats the
 * reader is a member of, counted from the later of the organization join and the channel join; never
 * a channel of someone else or a deleted one. Every message of a direct conversation also counts as
 * a notification.
 *
 * Each test creates its own organization and users and removes them in the cleanup, which removes
 * their channels and messages with them, so a database shared with a running backend is not disturbed.
 */
class ChatUnreadCountsRepositoryIT extends ObaIntegrationTest {

    private static final Instant ORGANIZATION_JOIN = Instant.parse("2026-09-01T08:00:00Z");
    private static final Instant CHANNEL_JOIN = Instant.parse("2026-10-01T08:00:00Z");

    @Autowired
    private ChatMessageRepository chatMessageRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();
    private UUID organizationId;
    private UUID ada;
    private UUID alan;
    private UUID grace;

    @BeforeEach
    void setUp() {
        organizationId = insertOrganization();
        ada = insertMember(insertUser("ada"));
        alan = insertMember(insertUser("alan"));
        grace = insertMember(insertUser("grace"));
    }

    @AfterEach
    void cleanUp() {
        // Memberships hold the organization without a cascade, so they go first.
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organization_members WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
        for (UUID id : userIds) {
            jdbc.update("DELETE FROM shrine.users WHERE id = ?", id);
        }
    }

    // The channel rows of ada's unread counts, without the thread rows.
    private List<ChatUnreadCountProjection> channelRowsOfAda() {
        List<ChatUnreadCountProjection> channelRows = new ArrayList<>();
        for (ChatUnreadCountProjection row : chatMessageRepository.findUnreadCountsByUsers(organizationId,
                List.of(ada))) {
            if (row.getThreadId() == null) {
                channelRows.add(row);
            }
        }
        return channelRows;
    }

    @Test
    @DisplayName("Every message of a public channel after the reader joined the organization is unread, and none notifies")
    void publicChannel_countsEveryMessageWithoutANotification() {
        // Arrange: alan wrote two messages to a public channel after ada joined the organization.
        UUID general = insertChannel("PUBLIC", null);
        insertMessage(general, alan, CHANNEL_JOIN.plusSeconds(60));
        insertMessage(general, alan, CHANNEL_JOIN.plusSeconds(120));

        // Act: ada's unread counts are read.
        List<ChatUnreadCountProjection> channelRows = channelRowsOfAda();

        // Assert: the channel has two unread messages and no notification.
        assertThat(channelRows)
                .extracting(ChatUnreadCountProjection::getChannelId, ChatUnreadCountProjection::getUnread,
                        ChatUnreadCountProjection::getMentionCount)
                .containsExactly(tuple(general, 2, 0));
    }

    @Test
    @DisplayName("A group chat counts only the messages written after the reader joined it")
    void groupChat_countsFromJoiningTheGroup() {
        // Arrange: a group chat of ada and alan; alan wrote one message before ada joined it and one after.
        UUID group = insertChannel("DIRECT", "GROUP");
        insertChannelMember(group, ada, CHANNEL_JOIN);
        insertChannelMember(group, alan, CHANNEL_JOIN);
        insertMessage(group, alan, CHANNEL_JOIN.minusSeconds(60));
        insertMessage(group, alan, CHANNEL_JOIN.plusSeconds(60));

        // Act: ada's unread counts are read.
        List<ChatUnreadCountProjection> channelRows = channelRowsOfAda();

        // Assert: one message of the group chat is unread.
        assertThat(channelRows)
                .extracting(ChatUnreadCountProjection::getChannelId, ChatUnreadCountProjection::getUnread)
                .containsExactly(tuple(group, 1));
    }

    @Test
    @DisplayName("Every unread message of a group chat the reader is in is also a notification")
    void groupChat_countsEveryUnreadMessageAsANotification() {
        // Arrange: a group chat of ada and alan; alan wrote one message after ada joined it.
        UUID group = insertChannel("DIRECT", "GROUP");
        insertChannelMember(group, ada, CHANNEL_JOIN);
        insertChannelMember(group, alan, CHANNEL_JOIN);
        insertMessage(group, alan, CHANNEL_JOIN.plusSeconds(60));

        // Act: ada's unread counts are read.
        List<ChatUnreadCountProjection> channelRows = channelRowsOfAda();

        // Assert: the message counts as one notification.
        assertThat(channelRows)
                .extracting(ChatUnreadCountProjection::getChannelId, ChatUnreadCountProjection::getMentionCount)
                .containsExactly(tuple(group, 1));
    }

    @Test
    @DisplayName("A group chat the reader is not in gives the reader no count")
    void groupChatOfOthers_givesNoRow() {
        // Arrange: a group chat of alan and grace, with a message from alan.
        UUID group = insertChannel("DIRECT", "GROUP");
        insertChannelMember(group, alan, CHANNEL_JOIN);
        insertChannelMember(group, grace, CHANNEL_JOIN);
        insertMessage(group, alan, CHANNEL_JOIN.plusSeconds(60));

        // Act: ada's unread counts are read.
        List<ChatUnreadCountProjection> channelRows = channelRowsOfAda();

        // Assert: ada has no row for it.
        assertThat(channelRows).extracting(ChatUnreadCountProjection::getChannelId).doesNotContain(group);
    }

    @Test
    @DisplayName("A deleted channel gives no count")
    void deletedChannel_givesNoRow() {
        // Arrange: a deleted public channel with a message from alan.
        UUID deleted = insertChannel("PUBLIC", null);
        insertMessage(deleted, alan, CHANNEL_JOIN.plusSeconds(60));
        jdbc.update("UPDATE kazan.chat_channels SET deleted = true WHERE id = ?", deleted);

        // Act: ada's unread counts are read.
        List<ChatUnreadCountProjection> channelRows = channelRowsOfAda();

        // Assert: ada has no row for it.
        assertThat(channelRows).extracting(ChatUnreadCountProjection::getChannelId).doesNotContain(deleted);
    }

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                id, "itest " + id);
        organizationIds.add(id);
        return id;
    }

    private UUID insertUser(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, last_name, status)
                VALUES (?, ?, ?, 'itest', 'ACTIVE'::shrine_identity_user_status_enum)
                """, id, name + "-" + id + "@itest.example", name);
        userIds.add(id);
        return id;
    }

    private UUID insertMember(UUID userId) {
        jdbc.update("""
                INSERT INTO shrine.organization_members (id, organization_id, user_id, deleted, created_at)
                VALUES (?, ?, ?, false, ?)
                """, UUID.randomUUID(), organizationId, userId, Timestamp.from(ORGANIZATION_JOIN));
        return userId;
    }

    private UUID insertChannel(String visibility, String directKind) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id,
                    direct_kind, space_id)
                VALUES (?, ?, ?, 'TEXT', 'GENERAL', CAST(? AS kazan_chat_channel_visibility_enum), ?,
                    CAST(? AS kazan_chat_direct_kind_enum), ?)
                """, id, "c " + id, "c-" + id, visibility, organizationId, directKind,
                ChatSpaceSeeds.spaceFor(jdbc, organizationId, visibility, "GENERAL"));
        return id;
    }

    private void insertChannelMember(UUID channelId, UUID userId, Instant joinedAt) {
        jdbc.update("""
                INSERT INTO kazan.chat_channel_members (id, channel_id, user_id, created_at)
                VALUES (?, ?, ?, ?)
                """, UUID.randomUUID(), channelId, userId, Timestamp.from(joinedAt));
    }

    private void insertMessage(UUID channelId, UUID authorId, Instant createdAt) {
        jdbc.update("""
                INSERT INTO kazan.chat_messages (id, channel_id, organization_id, author_id, content, created_at)
                VALUES (?, ?, ?, ?, 'hello', ?)
                """, UUID.randomUUID(), channelId, organizationId, authorId, Timestamp.from(createdAt));
    }
}
