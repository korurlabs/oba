package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.projection.ChatReadReceiptProjection;
import com.korur.oba.apps.chat.mock_data.ChatSpaceSeeds;
import com.korur.oba.apps.chat.repository.ChatReadStateRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the read receipt queries against the Flyway-migrated PostgreSQL schema, because which
 * readers they keep depends on the joins across the shrine and kazan schemas (memberships, account
 * status and kind, channel membership, thread membership) and on the join times they compute,
 * none of which a mock can check.
 *
 * Each test creates its own organization, users, channel and rows. The cleanup removes the
 * organization, which removes everything under it, and then the users, so a database shared with
 * a running backend is not disturbed.
 */
class ChatReadStateRepositoryIT extends ObaIntegrationTest {

    private static final Instant ORGANIZATION_JOIN = Instant.parse("2026-09-01T08:00:00Z");
    private static final Instant CHANNEL_JOIN = Instant.parse("2026-10-01T08:00:00Z");
    private static final Instant THREAD_CREATED = Instant.parse("2026-11-01T08:00:00Z");
    private static final Instant READ_AT = Instant.parse("2026-11-20T10:00:00Z");

    @Autowired
    private ChatReadStateRepository chatReadStateRepository;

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
        ada = insertMember(insertUser("ada"), organizationId);
        alan = insertMember(insertUser("alan"), organizationId);
        grace = insertMember(insertUser("grace"), organizationId);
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
    void publicChannel_listsEveryActivePersonWithTheirPosition() {
        // Arrange
        UUID channelId = insertChannel("PUBLIC");
        UUID message = insertMessage(channelId, null, ada, READ_AT);
        insertChannelReadState(alan, channelId, message, READ_AT);

        // Act
        List<ChatReadReceiptProjection> readers = chatReadStateRepository.findChannelReadReceipts(organizationId,
                channelId);

        // Assert
        assertThat(readers)
                .extracting(ChatReadReceiptProjection::getUserId, ChatReadReceiptProjection::getMemberSince,
                        ChatReadReceiptProjection::getLastReadMessageId, ChatReadReceiptProjection::getLastReadAt)
                .containsExactlyElementsOf(sorted(List.of(
                        tuple(ada, ORGANIZATION_JOIN, null, null),
                        tuple(alan, ORGANIZATION_JOIN, message, READ_AT),
                        tuple(grace, ORGANIZATION_JOIN, null, null))));
    }

    @Test
    void publicChannel_leavesOutAgentsInactiveAccountsFormerMembersAndOtherOrganizations() {
        // Arrange
        UUID channelId = insertChannel("PUBLIC");
        insertMember(insertAgent(), organizationId);
        insertMember(insertUserWithStatus("pending", "PENDING_ONBOARDING"), organizationId);
        UUID former = insertUser("former");
        jdbc.update("""
                INSERT INTO shrine.organization_members (id, organization_id, user_id, deleted)
                VALUES (?, ?, ?, true)
                """, UUID.randomUUID(), organizationId, former);
        insertMember(insertUser("outsider"), insertOrganization());

        // Act
        List<ChatReadReceiptProjection> readers = chatReadStateRepository.findChannelReadReceipts(organizationId,
                channelId);

        // Assert
        assertThat(readers).extracting(ChatReadReceiptProjection::getUserId)
                .containsExactlyElementsOf(sortedIds(List.of(ada, alan, grace)));
    }

    @Test
    @DisplayName("A group chat member reads from the later of joining the organization and joining the group")
    void groupChat_memberSinceIsTheLaterJoin() {
        // Arrange
        // A group chat: ada joined it after joining the organization, alan before.
        UUID channelId = insertGroupChat();
        insertChannelMember(channelId, ada, CHANNEL_JOIN);
        insertChannelMember(channelId, alan, ORGANIZATION_JOIN.minusSeconds(3600));

        // Act: the read receipts of the group chat are read.
        List<ChatReadReceiptProjection> readers = chatReadStateRepository.findChannelReadReceipts(organizationId,
                channelId);

        // Assert: ada reads from joining the group, alan from joining the organization.
        assertThat(readers)
                .extracting(ChatReadReceiptProjection::getUserId, ChatReadReceiptProjection::getMemberSince)
                .containsExactlyElementsOf(sorted(List.of(
                        tuple(ada, CHANNEL_JOIN),
                        tuple(alan, ORGANIZATION_JOIN))));
    }

    @Test
    void directConversation_listsOnlyItsMembers() {
        // Arrange: a group of ada and alan; grace is in the organization, not in the group
        UUID channelId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id,
                    direct_kind)
                VALUES (?, '', ?, 'TEXT', 'GENERAL', 'DIRECT', ?, 'GROUP')
                """, channelId, "dm-" + channelId, organizationId);
        insertChannelMember(channelId, ada, CHANNEL_JOIN);
        insertChannelMember(channelId, alan, CHANNEL_JOIN);

        // Act
        List<ChatReadReceiptProjection> readers = chatReadStateRepository.findChannelReadReceipts(organizationId,
                channelId);

        // Assert
        assertThat(readers)
                .extracting(ChatReadReceiptProjection::getUserId, ChatReadReceiptProjection::getMemberSince)
                .containsExactlyElementsOf(sorted(List.of(
                        tuple(ada, CHANNEL_JOIN),
                        tuple(alan, CHANNEL_JOIN))));
    }

    @Test
    @DisplayName("A thread lists its members who still read the group chat, each with the thread's own read position")
    void thread_listsItsMembersWhoStillReadTheChannelWithTheThreadPosition() {
        // Arrange
        // A group chat of ada and alan with a thread both follow.
        UUID channelId = insertGroupChat();
        insertChannelMember(channelId, ada, CHANNEL_JOIN);
        insertChannelMember(channelId, alan, CHANNEL_JOIN);
        UUID root = insertMessage(channelId, null, ada, THREAD_CREATED);
        UUID threadId = insertThread(channelId, root, ada);
        insertThreadMember(threadId, ada);
        insertThreadMember(threadId, alan);
        // Grace follows the thread but left the group, so she no longer reads it.
        insertThreadMember(threadId, grace);
        UUID reply = insertMessage(channelId, threadId, ada, READ_AT);
        insertThreadReadState(alan, channelId, threadId, reply, READ_AT);
        // A channel position is not a thread position.
        insertChannelReadState(ada, channelId, root, THREAD_CREATED);

        // Act: the read receipts of the thread are read.
        List<ChatReadReceiptProjection> readers = chatReadStateRepository.findThreadReadReceipts(organizationId,
                threadId);

        // Assert: ada and alan are listed from the thread's creation, alan at his reply position; grace is not.
        assertThat(readers)
                .extracting(ChatReadReceiptProjection::getUserId, ChatReadReceiptProjection::getMemberSince,
                        ChatReadReceiptProjection::getLastReadMessageId, ChatReadReceiptProjection::getLastReadAt)
                .containsExactlyElementsOf(sorted(List.of(
                        tuple(ada, THREAD_CREATED, null, null),
                        tuple(alan, THREAD_CREATED, reply, READ_AT))));
    }

    // ── Fixtures ─────────────────────────────────────────────────────────────

    /**
     * Orders expected rows by user ID as PostgreSQL orders uuid values: byte by byte, which is the
     * order of their lower-case text. Java's UUID.compareTo compares signed halves and differs.
     */
    private static List<Tuple> sorted(List<Tuple> rows) {
        return rows.stream().sorted(Comparator.comparing(row -> row.toList().getFirst().toString())).toList();
    }

    private static List<UUID> sortedIds(List<UUID> ids) {
        return ids.stream().sorted(Comparator.comparing(UUID::toString)).toList();
    }

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                id, "itest " + id);
        organizationIds.add(id);
        return id;
    }

    private UUID insertUser(String name) {
        return insertUserWithStatus(name, "ACTIVE");
    }

    private UUID insertUserWithStatus(String name, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, last_name, status)
                VALUES (?, ?, ?, 'itest', CAST(? AS shrine_identity_user_status_enum))
                """, id, name + "-" + id + "@itest.example", name, status);
        userIds.add(id);
        return id;
    }

    private UUID insertAgent() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, status, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id)
                VALUES (?, ?, ?, 'ACTIVE'::shrine_identity_user_status_enum, 'AGENT'::shrine_identity_user_kind_enum,
                        'CYBERSECURITY_ENGINEER'::shrine_identity_agent_role_enum,
                        'ROUTINE'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?)
                """, id, id + "@example.test", "agent " + id, organizationId);
        userIds.add(id);
        return id;
    }

    private UUID insertMember(UUID userId, UUID organization) {
        jdbc.update("""
                INSERT INTO shrine.organization_members (id, organization_id, user_id, deleted, created_at)
                VALUES (?, ?, ?, false, ?)
                """, UUID.randomUUID(), organization, userId, Timestamp.from(ORGANIZATION_JOIN));
        return userId;
    }

    private UUID insertChannel(String visibility) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id,
                    space_id)
                VALUES (?, ?, ?, 'TEXT', 'GENERAL', CAST(? AS kazan_chat_channel_visibility_enum), ?, ?)
                """, id, "c " + id, "c-" + id, visibility, organizationId,
                ChatSpaceSeeds.spaceFor(jdbc, organizationId, visibility, "GENERAL"));
        return id;
    }

    // A group chat of the organization, with no members yet.
    private UUID insertGroupChat() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id,
                    direct_kind)
                VALUES (?, ?, ?, 'TEXT', 'GENERAL', 'DIRECT', ?, 'GROUP')
                """, id, "g " + id, "g-" + id, organizationId);
        return id;
    }

    private void insertChannelMember(UUID channelId, UUID userId, Instant joinedAt) {
        jdbc.update("""
                INSERT INTO kazan.chat_channel_members (id, channel_id, user_id, created_at)
                VALUES (?, ?, ?, ?)
                """, UUID.randomUUID(), channelId, userId, Timestamp.from(joinedAt));
    }

    private UUID insertMessage(UUID channelId, UUID threadId, UUID authorId, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_messages (id, channel_id, thread_id, organization_id, author_id, content,
                    created_at)
                VALUES (?, ?, ?, ?, ?, 'hello', ?)
                """, id, channelId, threadId, organizationId, authorId, Timestamp.from(createdAt));
        return id;
    }

    private UUID insertThread(UUID channelId, UUID rootMessageId, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_threads (id, title, root_message_id, last_message_at, channel_id,
                    organization_id, created_by_id, created_at)
                VALUES (?, 'thread', ?, now(), ?, ?, ?, ?)
                """, id, rootMessageId, channelId, organizationId, createdBy, Timestamp.from(THREAD_CREATED));
        return id;
    }

    private void insertThreadMember(UUID threadId, UUID userId) {
        jdbc.update("""
                INSERT INTO kazan.chat_thread_members (id, thread_id, user_id)
                VALUES (?, ?, ?)
                """, UUID.randomUUID(), threadId, userId);
    }

    private void insertChannelReadState(UUID userId, UUID channelId, UUID messageId, Instant readAt) {
        jdbc.update("""
                INSERT INTO kazan.chat_read_states (id, user_id, organization_id, channel_id, thread_id,
                    last_read_message_id, last_read_at)
                VALUES (?, ?, ?, ?, NULL, ?, ?)
                """, UUID.randomUUID(), userId, organizationId, channelId, messageId, Timestamp.from(readAt));
    }

    private void insertThreadReadState(UUID userId, UUID channelId, UUID threadId, UUID messageId, Instant readAt) {
        jdbc.update("""
                INSERT INTO kazan.chat_read_states (id, user_id, organization_id, channel_id, thread_id,
                    last_read_message_id, last_read_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), userId, organizationId, channelId, threadId, messageId,
                Timestamp.from(readAt));
    }
}
