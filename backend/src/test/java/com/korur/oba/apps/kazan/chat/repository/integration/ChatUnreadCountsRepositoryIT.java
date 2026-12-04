package com.korur.oba.apps.kazan.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.projection.ChatUnreadCountProjection;
import com.korur.oba.apps.kazan.chat.repository.ChatMessageRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the unread counts query against the Flyway-migrated PostgreSQL schema, for which channels a
 * reader gets a row: every public channel, and the private channels and direct conversations the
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

    @Test
    void readerGetsPublicChannelsAndOnlyTheirOwnPrivateAndDirectOnes() {
        // Arrange
        UUID general = insertChannel("PUBLIC", null);
        UUID privateMine = insertChannel("PRIVATE", null);
        insertChannelMember(privateMine, ada, CHANNEL_JOIN);
        UUID privateOthers = insertChannel("PRIVATE", null);
        insertChannelMember(privateOthers, alan, CHANNEL_JOIN);
        UUID directMine = insertChannel("DIRECT", "GROUP");
        insertChannelMember(directMine, ada, CHANNEL_JOIN);
        insertChannelMember(directMine, alan, CHANNEL_JOIN);
        UUID directOthers = insertChannel("DIRECT", "GROUP");
        insertChannelMember(directOthers, alan, CHANNEL_JOIN);
        insertChannelMember(directOthers, grace, CHANNEL_JOIN);
        UUID deleted = insertChannel("PUBLIC", null);
        jdbc.update("UPDATE kazan.chat_channels SET deleted = true WHERE id = ?", deleted);

        // A message before ada joined the private channel does not count there; one after does.
        insertMessage(privateMine, alan, CHANNEL_JOIN.minusSeconds(60));
        insertMessage(privateMine, alan, CHANNEL_JOIN.plusSeconds(60));
        insertMessage(general, alan, CHANNEL_JOIN.plusSeconds(60));
        insertMessage(general, alan, CHANNEL_JOIN.plusSeconds(120));
        insertMessage(directMine, alan, CHANNEL_JOIN.plusSeconds(60));

        // Act
        List<ChatUnreadCountProjection> rows = chatMessageRepository.findUnreadCountsByUsers(organizationId,
                List.of(ada));

        // Assert: one row per readable channel; every direct message is a notification
        assertThat(rows).filteredOn(row -> row.getThreadId() == null)
                .extracting(ChatUnreadCountProjection::getChannelId, ChatUnreadCountProjection::getUnread,
                        ChatUnreadCountProjection::getMentionCount)
                .containsExactlyInAnyOrder(
                        tuple(general, 2, 0),
                        tuple(privateMine, 1, 0),
                        tuple(directMine, 1, 1));
        assertThat(rows).extracting(ChatUnreadCountProjection::getChannelId)
                .doesNotContain(privateOthers, directOthers, deleted);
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
                    direct_kind)
                VALUES (?, ?, ?, 'TEXT', 'GENERAL', CAST(? AS kazan_chat_channel_visibility_enum), ?,
                    CAST(? AS kazan_chat_direct_kind_enum))
                """, id, "c " + id, "c-" + id, visibility, organizationId, directKind);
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
