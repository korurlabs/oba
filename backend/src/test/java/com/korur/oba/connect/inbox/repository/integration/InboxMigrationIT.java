package com.korur.oba.connect.inbox.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.connect.inbox.repository.InboxNotificationRepository;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves V1_2_246 (inbox notifications) on scratch databases: it applies to a database at 1.2.242 and to an empty
 * one, its checks refuse a path a browser would turn into another host and an empty subject, and its foreign keys
 * remove or keep rows as the delete rules say. The entity group works on the application database, whose start under
 * ddl-auto=validate already proves the mapping: it saves and reloads a notification, and it compares the enum types
 * with the Java enums there, because a later migration (such as V1_2_258) may add a value the Java enum already has.
 *
 * The schema at 1.2.242 is built once for the class and every migration, constraint and delete rule test migrates
 * its own copy of it (see ScratchDatabases), so the database the application runs on is touched only by the entity
 * group, which needs no copy.
 */
@DisplayName("V1_2_246 inbox notifications")
class InboxMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.242";
    private static final String AFTER = "1.2.246";
    private static final String TABLE = "shrine.inbox_notifications";

    private static ScratchDatabases databases;

    @Autowired
    private DataSourceProperties dataSource;
    @Autowired
    private InboxNotificationRepository inboxNotificationRepository;

    private String scratchName;
    private JdbcTemplate jdbc;
    private UUID organizationId;
    private UUID recipientId;
    private UUID actorId;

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

    /**
     * Paths that a browser could resolve against another host, or that are not one plain absolute path.
     */
    static List<Arguments> unsafePaths() {
        return List.of(
                Arguments.of("//x", "a protocol-relative path"),
                Arguments.of("x", "a relative path"),
                Arguments.of("/\\x", "a path with a backslash after the slash"),
                Arguments.of("/a\tb", "a path with a tab"),
                Arguments.of("/a b", "a path with a space"));
    }

    /**
     * Gives each test of a group that works on the schema its own copy of the template, dropped after the test,
     * so no test sees rows or schema changes of another.
     */
    abstract class ScratchCopyGroup {

        @BeforeEach
        void createScratchDatabase() throws SQLException {
            scratchName = databases.createCopy();
            jdbc = jdbcOn(databases, scratchName);
        }

        @AfterEach
        void dropScratchDatabase() throws SQLException {
            if (scratchName != null) {
                databases.drop(scratchName);
                scratchName = null;
            }
        }
    }

    @Nested
    @DisplayName("Applying the migration")
    class Migration extends ScratchCopyGroup {

        @Test
        @DisplayName("A database at the previous version gains the inbox table and its indexes")
        void currentDatabase_migratesToTheInboxVersion() {
            // Arrange: the copy is at the previous version and has no inbox table yet.
            assertFalse(tableExists(jdbc));

            // Act: migrate the copy to the inbox version.
            databases.migrate(scratchName, AFTER);

            // Assert: the table and each of its indexes exist.
            assertTrue(tableExists(jdbc));
            String[] indexes = {"inbox_notifications_recipient_list_idx", "inbox_notifications_unread_idx",
                    "inbox_notifications_organization_id_idx", "inbox_notifications_actor_id_idx"};
            for (String index : indexes) {
                assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM pg_indexes WHERE schemaname = 'shrine' "
                        + "AND tablename = 'inbox_notifications' AND indexname = ?", Long.class, index), index);
            }
        }

        @Test
        @DisplayName("An empty database migrates to the inbox version from scratch")
        void emptyDatabase_migratesFromScratch() throws SQLException {
            // Arrange: no schema exists before the template is built.
            // Act: build a template from an empty database up to the inbox version and copy it.
            // Assert: the copy holds the inbox table.
            try (ScratchDatabases fresh = ScratchDatabases.migratedTo(dataSource, AFTER)) {
                String copy = fresh.createCopy();
                try {
                    assertTrue(tableExists(jdbcOn(fresh, copy)));
                } finally {
                    fresh.drop(copy);
                }
            }
        }
    }

    @Nested
    @DisplayName("Checking a new row")
    class Constraints extends ScratchCopyGroup {

        @BeforeEach
        void migrateAndSeed() {
            seedAtTheInboxVersion();
        }

        @Test
        @DisplayName("A row with a known app and kind, a subject and a safe path is stored")
        void validRows_insert() {
            // Arrange: the copy is migrated and holds an organization, a recipient and an actor.
            // Act: insert a ticket row and a chat row with a query string.
            insert("KAZAN", "TICKET_ASSIGNED", "Ticket K-1", "/ticket/K-1");
            insert("KAZAN", "CHAT_MENTION", "General", "/chats?channelId=1&jump=2");

            // Assert: both rows are stored.
            assertEquals(2L, jdbc.queryForObject("SELECT count(*) FROM " + TABLE, Long.class));
        }

        @Test
        @DisplayName("A row with an unknown app is refused by the app enum type")
        void unknownApp_isRefusedByTheAppEnumType() {
            // Arrange: the copy is migrated and seeded.
            // Act and Assert: an app the enum type does not hold is refused.
            assertEnumRefuses("shrine_inbox_notification_app_enum", "NOPE", "MENTIONED");
        }

        @Test
        @DisplayName("A row with an unknown kind is refused by the kind enum type")
        void unknownKind_isRefusedByTheKindEnumType() {
            // Arrange: the copy is migrated and seeded.
            // Act and Assert: a kind the enum type does not hold is refused.
            assertEnumRefuses("shrine_inbox_notification_kind_enum", "KAZAN", "NOPE");
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("com.korur.oba.connect.inbox.repository.integration.InboxMigrationIT#unsafePaths")
        @DisplayName("A path a browser could send to another host is refused by the path check")
        void unsafePath_isRefusedByThePathCheck(String path, String description) {
            // Arrange: the copy is migrated and seeded.
            // Act and Assert: a row with the unsafe path breaks the path check.
            assertCheckRefuses("inbox_notifications_path_ck", "Subject", path);
        }

        @Test
        @DisplayName("A row with an empty subject is refused by the subject check")
        void emptySubject_isRefusedByTheSubjectCheck() {
            // Arrange: the copy is migrated and seeded.
            // Act and Assert: a row with an empty subject breaks the subject check.
            assertCheckRefuses("inbox_notifications_subject_ck", "", "/ticket/K-1");
        }
    }

    @Nested
    @DisplayName("Deleting a referenced row")
    class DeleteRules extends ScratchCopyGroup {

        @BeforeEach
        void migrateAndSeed() {
            seedAtTheInboxVersion();
        }

        @Test
        @DisplayName("Deleting the recipient removes its notifications")
        void deletingTheRecipient_removesItsRows() {
            // Arrange: one notification for the seeded recipient, actor and organization.
            UUID id = insert("KAZAN", "TICKET_ASSIGNED", "Ticket K-1", "/ticket/K-1");

            // Act: delete the recipient.
            jdbc.update("DELETE FROM shrine.users WHERE id = ?", recipientId);

            // Assert: the notification is gone with its recipient.
            assertEquals(0L, rowCount(id));
        }

        @Test
        @DisplayName("Deleting the actor keeps the notification without an actor")
        void deletingTheActor_keepsTheRowWithoutActor() {
            // Arrange: one notification for the seeded recipient, actor and organization.
            UUID id = insert("KAZAN", "TICKET_ASSIGNED", "Ticket K-1", "/ticket/K-1");

            // Act: delete the actor.
            jdbc.update("DELETE FROM shrine.users WHERE id = ?", actorId);

            // Assert: the notification stays and no longer names an actor.
            assertEquals(1L, rowCount(id));
            assertNull(jdbc.queryForObject("SELECT actor_id FROM " + TABLE + " WHERE id = ?", UUID.class, id));
        }

        @Test
        @DisplayName("Deleting the organization removes its notifications")
        void deletingTheOrganization_removesItsRows() {
            // Arrange: one notification for the seeded recipient, actor and organization.
            UUID id = insert("KAZAN", "TICKET_ASSIGNED", "Ticket K-1", "/ticket/K-1");

            // Act: delete the organization.
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);

            // Assert: the notification is gone with its organization.
            assertEquals(0L, rowCount(id));
        }
    }

    @Nested
    @DisplayName("Mapping the entity")
    class Entity {

        @Test
        @DisplayName("A saved notification reloads with every field it was saved with")
        void savedNotification_reloadsWithEveryField() {
            // Arrange: an organization, a recipient, an actor and a read time on the application database.
            UUID organization = createOrganization().getId();
            UUID recipient = createUser().getId();
            UUID actor = createUser().getId();
            Instant readAt = Instant.parse("2026-03-04T05:06:07.123456Z");

            // Act: save a notification and load it again by its ID.
            InboxNotification saved = inboxNotificationRepository.saveAndFlush(InboxNotification.builder()
                    .organizationId(organization).recipientId(recipient).actorId(actor).app(App.KALKAN)
                    .kind(InboxNotificationKind.MENTIONED).subject("Access policy").path("/pages/1")
                    .readAt(readAt).build());

            InboxNotification loaded = inboxNotificationRepository.findById(saved.getId()).orElseThrow();

            // Assert: every field comes back as saved and both timestamps are set.
            assertEquals(organization, loaded.getOrganizationId());
            assertEquals(recipient, loaded.getRecipientId());
            assertEquals(actor, loaded.getActorId());
            assertEquals(App.KALKAN, loaded.getApp());
            assertEquals(InboxNotificationKind.MENTIONED, loaded.getKind());
            assertEquals("Access policy", loaded.getSubject());
            assertEquals("/pages/1", loaded.getPath());
            assertEquals(readAt, loaded.getReadAt());
            assertNotNull(loaded.getCreatedAt());
            assertNotNull(loaded.getUpdatedAt());
        }

        @Test
        @DisplayName("The app and kind enum types hold the same values as the Java enums, in order")
        void enumTypes_matchTheJavaEnums() {
            // Arrange: list the names of both Java enums. A later migration may add a value, so the types are read
            // on the application database, which holds every migration, and not on a copy stopped at this version.
            List<String> apps = new ArrayList<>();
            for (App app : App.values()) {
                apps.add(app.name());
            }
            List<String> kinds = new ArrayList<>();
            for (InboxNotificationKind kind : InboxNotificationKind.values()) {
                kinds.add(kind.name());
            }

            // Act: read the values of both database enum types.
            List<String> appValues = jdbcTemplate.queryForList(
                    "SELECT unnest(enum_range(NULL::shrine_inbox_notification_app_enum))::text", String.class);
            List<String> kindValues = jdbcTemplate.queryForList(
                    "SELECT unnest(enum_range(NULL::shrine_inbox_notification_kind_enum))::text", String.class);

            // Assert: each database type holds exactly the Java values.
            assertEquals(apps, appValues);
            assertEquals(kinds, kindValues);
        }
    }

    // ---- helpers ----

    private static JdbcTemplate jdbcOn(ScratchDatabases owner, String name) {
        return new JdbcTemplate(new DriverManagerDataSource(owner.urlOf(name), owner.username(), owner.password()));
    }

    private static boolean tableExists(JdbcTemplate template) {
        return template.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, TABLE);
    }

    private void seedAtTheInboxVersion() {
        databases.migrate(scratchName, AFTER);
        organizationId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", organizationId,
                "org " + organizationId);
        recipientId = user();
        actorId = user();
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        return id;
    }

    private UUID insert(String app, String kind, String subject, String path) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO " + TABLE + " (id, organization_id, recipient_id, actor_id, app, kind, subject, path) "
                + "VALUES (?, ?, ?, ?, CAST(? AS shrine_inbox_notification_app_enum), "
                + "CAST(? AS shrine_inbox_notification_kind_enum), ?, ?)",
                id, organizationId, recipientId, actorId, app, kind, subject, path);
        return id;
    }

    private long rowCount(UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM " + TABLE + " WHERE id = ?", Long.class, id);
    }

    /** The type name also appears in the SQL text, so the refused value is asserted right after it. */
    private void assertEnumRefuses(String type, String app, String kind) {
        DataAccessException failure = assertThrows(DataAccessException.class,
                () -> insert(app, kind, "Subject", "/ticket/K-1"));
        assertTrue(failure.getMessage().contains(type + ": \"NOPE\""), failure.getMessage());
    }

    private void assertCheckRefuses(String constraint, String subject, String path) {
        DataIntegrityViolationException failure = assertThrows(DataIntegrityViolationException.class,
                () -> insert("KAZAN", "TICKET_ASSIGNED", subject, path), path);
        assertTrue(failure.getMessage().contains(constraint), failure.getMessage());
    }
}
