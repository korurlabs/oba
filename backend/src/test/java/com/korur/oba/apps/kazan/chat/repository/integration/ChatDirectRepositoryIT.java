package com.korur.oba.apps.kazan.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.projection.ChatDirectConversationProjection;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the direct message queries against the Flyway-migrated PostgreSQL schema: the inbox query with
 * its LATERAL newest message, and the one-statement open of a pair's conversation, whose
 * ON CONFLICT through the partial unique index chat_channels_direct_key_uk cannot be checked on a mock.
 *
 * Each test creates its own organization and users and removes them in the cleanup, which removes
 * their channels and messages with them, so a database shared with a running backend is not disturbed.
 */
class ChatDirectRepositoryIT extends ObaIntegrationTest {

    private static final Instant CREATED = Instant.parse("2026-11-01T08:00:00Z");

    @Autowired
    private ChatChannelRepository chatChannelRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();
    private UUID organizationId;
    private UUID ada;
    private UUID alan;
    private UUID grace;

    @BeforeEach
    void setUp() {
        organizationId = insertOrganization();
        ada = insertUser("ada");
        alan = insertUser("alan");
        grace = insertUser("grace");
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
        for (UUID id : userIds) {
            jdbc.update("DELETE FROM shrine.users WHERE id = ?", id);
        }
    }

    @Test
    void findDirectConversations_listsOnlyTheReadersLiveConversationsWithTheirNewestMessageMostRecentFirst() {
        // Arrange
        UUID quiet = insertDirect("GROUP", null, CREATED.plusSeconds(10), ada, alan, grace);
        UUID busy = insertDirect("ONE_TO_ONE", key(ada, alan), CREATED, ada, alan);
        insertMessage(busy, ada, CREATED.plusSeconds(20), false, null);
        UUID newest = insertMessage(busy, alan, CREATED.plusSeconds(30), false, null);
        // A deleted message is never the newest message.
        insertMessage(busy, ada, CREATED.plusSeconds(40), true, null);
        UUID notMine = insertDirect("ONE_TO_ONE", key(alan, grace), CREATED.plusSeconds(50), alan, grace);
        UUID deleted = insertDirect("ONE_TO_ONE", key(ada, grace), CREATED.plusSeconds(60), ada, grace);
        jdbc.update("UPDATE kazan.chat_channels SET deleted = true WHERE id = ?", deleted);

        // Act
        List<ChatDirectConversationProjection> inbox = chatChannelRepository.findDirectConversations(
                organizationId, ada, null, 10);

        // Assert
        assertThat(inbox)
                .extracting(ChatDirectConversationProjection::getChannelId,
                        ChatDirectConversationProjection::getLastMessageId,
                        ChatDirectConversationProjection::getLastActivityAt)
                .containsExactly(
                        tuple(busy, newest, CREATED.plusSeconds(30)),
                        tuple(quiet, null, CREATED.plusSeconds(10)));
        assertThat(inbox).extracting(ChatDirectConversationProjection::getChannelId)
                .doesNotContain(notMine, deleted);
        assertThat(chatChannelRepository.findDirectConversations(organizationId, ada, quiet, 10))
                .extracting(ChatDirectConversationProjection::getChannelId)
                .containsExactly(quiet);
    }

    @Test
    void insertDirectIfAbsent_twoOpensAtTheSameMoment_createOneConversation() throws Exception {
        // Arrange
        String directKey = key(ada, alan);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<Integer>> opens = new ArrayList<>();

        // Act: both callers insert in their own transaction as soon as the latch opens
        try {
            for (UUID opener : List.of(ada, alan)) {
                opens.add(pool.submit(() -> {
                    start.await();
                    UUID id = UUID.randomUUID();
                    return new TransactionTemplate(transactionManager).execute(status ->
                            chatChannelRepository.insertDirectIfAbsent(id, organizationId, opener, directKey,
                                    "dm-" + id));
                }));
            }
            start.countDown();
            int created = 0;
            for (Future<Integer> open : opens) {
                created += open.get(30, TimeUnit.SECONDS);
            }

            // Assert
            assertThat(created).isEqualTo(1);
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM kazan.chat_channels
                    WHERE organization_id = ? AND direct_key = ? AND deleted = false
                    """, Integer.class, organizationId, directKey)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private static String key(UUID first, UUID second) {
        return first.compareTo(second) < 0 ? first + ":" + second : second + ":" + first;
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

    private UUID insertDirect(String kind, String directKey, Instant createdAt, UUID... members) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id,
                    direct_kind, direct_key, created_at)
                VALUES (?, '', ?, 'TEXT', 'GENERAL', 'DIRECT', ?, CAST(? AS kazan_chat_direct_kind_enum), ?, ?)
                """, id, "dm-" + id, organizationId, kind, directKey, Timestamp.from(createdAt));
        for (UUID member : members) {
            jdbc.update("""
                    INSERT INTO kazan.chat_channel_members (id, channel_id, user_id, created_at)
                    VALUES (?, ?, ?, ?)
                    """, UUID.randomUUID(), id, member, Timestamp.from(createdAt));
        }
        return id;
    }

    private UUID insertMessage(UUID channelId, UUID authorId, Instant createdAt, boolean deleted, UUID threadId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_messages (id, channel_id, thread_id, organization_id, author_id, content,
                    deleted, created_at)
                VALUES (?, ?, ?, ?, ?, 'hello', ?, ?)
                """, id, channelId, threadId, organizationId, authorId, deleted, Timestamp.from(createdAt));
        return id;
    }
}
