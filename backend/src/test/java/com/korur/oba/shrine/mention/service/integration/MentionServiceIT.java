package com.korur.oba.shrine.mention.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import org.awaitility.Awaitility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.service.MentionService;
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.support.RequestStatements;

import static com.korur.oba.shrine.mention.mock_data.MentionMocks.entityToken;
import static com.korur.oba.shrine.mention.mock_data.MentionMocks.userToken;

/**
 * Purpose:
 * Runs the sync of a source's mentions against the migrated PostgreSQL schema, with real transactions, the real
 * app grants and the real providers of users and tickets.
 *
 * Bigger picture:
 * Only the real stack shows that the stored rows equal the saved text after a commit, a rollback and two saves at
 * the same time. The rows are read with plain SQL, so a test sees what was written. Each test makes its own
 * organization and source, so a database shared with other tests is not disturbed.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Storing the mentions of a saved text")
class MentionServiceIT extends AbstractTenantIT {

    @Autowired
    private MentionService mentionService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Tenant tenant;
    // A signed-in MEMBER, so an app grant decides what they may open; an OWNER opens every app without one.
    private Person author;
    private User owner;
    private User admin;
    private User member;
    // The saved source is a ticket by id only, as a mention row has no foreign key to its source. A test about
    // the inbox saves a real ticket instead, because nobody is told about a source that cannot be read.
    private UUID sourceId;

    // A ticket as its creator got it back.
    private record CreatedTicket(UUID id, String key) {
    }

    // One stored row, every column a sync can set or must leave alone.
    private record StoredMention(UUID id, MentionEntityType targetType, UUID targetId, String label, int position,
                                 boolean viaBroadcast, UUID createdById, Instant createdAt, Instant updatedAt) {
    }

    // One inbox notification as its recipient gets it.
    private record InboxRow(UUID recipientId, UUID actorId, String app, String kind, String subject, String path) {
    }

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        author = signIn(tenant, "author");
        owner = tenant.owner().getUser();
        admin = tenant.admin().getUser();
        member = tenant.member().getUser();
        sourceId = UUID.randomUUID();
    }

    @Nested
    @DisplayName("Making the stored mentions equal to the saved text")
    class SyncMentions {

        @Test
        @DisplayName("A save changes only the rows of its own source in its own organization")
        void rowsOfOtherSourcesAndOrganizations_areUntouched() {
            // Arrange
            // The source mentions the member.
            save(aSave(author.user(), userToken(member.getId())));
            // Another source of the organization mentions the member too, and so does a user with the source's id.
            UUID otherSourceId = UUID.randomUUID();
            List<StoredMention> otherSource =
                    aSourceMentioning(member, MentionEntityType.TICKET, otherSourceId, tenant, author.user());
            List<StoredMention> otherType =
                    aSourceMentioning(member, MentionEntityType.USER, sourceId, tenant, author.user());
            // A source with the same type and id in a second organization mentions someone there.
            Tenant second = newTenant();
            List<StoredMention> otherOrganization = aSourceMentioning(second.member().getUser(),
                    MentionEntityType.TICKET, sourceId, second, second.admin().getUser());

            // Act: the source is saved again and mentions the admin instead.
            save(aSave(author.user(), userToken(admin.getId())));

            // Assert
            // The source has only its new mention.
            assertThat(storedMentions()).extracting(StoredMention::targetId).containsExactly(admin.getId());
            // Each of the others had one row and still has the very same one.
            assertThat(otherSource).hasSize(1);
            assertThat(storedMentions(tenant, MentionEntityType.TICKET, otherSourceId)).isEqualTo(otherSource);
            assertThat(otherType).hasSize(1);
            assertThat(storedMentions(tenant, MentionEntityType.USER, sourceId)).isEqualTo(otherType);
            assertThat(otherOrganization).hasSize(1);
            assertThat(storedMentions(second, MentionEntityType.TICKET, sourceId)).isEqualTo(otherOrganization);
        }

        @Test
        @DisplayName("A ticket the author cannot read and a user of another organization are not stored")
        void unreadableTicketAndForeignUser_areNotStored() throws Exception {
            // Arrange
            // The author has a ticket of their own, and a colleague has one on a board the author is not on.
            CreatedTicket readable = aTicket(author, "Readable");
            CreatedTicket unreadable = aTicket(signIn(tenant, "colleague"), "Unreadable");
            // Someone belongs to another organization only.
            User foreigner = newTenant().member().getUser();

            // Act: the author names all of them and a member of the organization.
            save(aSave(author.user(), userToken(foreigner.getId()) + " " + userToken(member.getId()) + " "
                    + entityToken(MentionEntityType.TICKET, unreadable.id()) + " "
                    + entityToken(MentionEntityType.TICKET, readable.id())));

            // Assert: only the readable ticket and the member have a row.
            assertThat(storedMentions()).extracting(StoredMention::targetId)
                    .containsExactly(readable.id(), member.getId());
        }

        @Test
        @DisplayName("Once Kazan is closed to the author, saving the same text removes the ticket's row")
        void closedKazan_dropsTheTicket() throws Exception {
            // Arrange
            // The author, an ordinary member, mentions their own ticket and a member.
            CreatedTicket ticket = aTicket(author, "Closed later");
            String text = entityToken(MentionEntityType.TICKET, ticket.id()) + " " + userToken(member.getId());
            save(aSave(author.user(), text));
            List<StoredMention> whileOpen = storedMentions();
            // The organization takes Kazan away from everyone but its owners.
            closeKazan();

            // Act: the author saves the same text again.
            save(aSave(author.user(), text));

            // Assert
            // Both were stored while Kazan was open.
            assertThat(whileOpen).extracting(StoredMention::targetId).containsExactly(ticket.id(), member.getId());
            // Only the member is left.
            assertThat(storedMentions()).extracting(StoredMention::targetId).containsExactly(member.getId());
        }

        @Test
        @DisplayName("A target that stays keeps its row and first author, and takes the new label, position and flag")
        void keptTarget_keepsItsIdentityAndTakesTheNewSnapshot() {
            // Arrange
            // The author names the owner and then the member, who has no name yet and so shows the email.
            save(aSave(author.user(), userToken(owner.getId()) + " " + userToken(member.getId())));
            StoredMention before = storedMentions().get(1);
            // The member gets a name.
            jdbcTemplate.update("UPDATE shrine.users SET first_name = 'Ada', last_name = 'Lovelace' WHERE id = ?",
                    member.getId());

            // Act: the admin saves a text that names nobody and reaches the member by a broadcast.
            save(aSave(admin, "Hello everyone", List.of(), Set.of(member.getId())));

            // Assert
            // The member was second, named directly, with the email as label.
            assertThat(before.targetId()).isEqualTo(member.getId());
            assertThat(before.label()).isEqualTo(member.getEmail());
            assertThat(before.position()).isEqualTo(1);
            assertThat(before.viaBroadcast()).isFalse();
            // The member is the only target left, in the same row, created when and by whom it was before.
            assertThat(storedMentions()).hasSize(1);
            StoredMention after = storedMentions().getFirst();
            assertThat(after.id()).isEqualTo(before.id());
            assertThat(after.createdAt()).isEqualTo(before.createdAt());
            assertThat(after.createdById()).isEqualTo(author.user().getId());
            // The label, the position and the broadcast mark are those of the second save.
            assertThat(after.label()).isEqualTo("Ada Lovelace");
            assertThat(after.position()).isZero();
            assertThat(after.viaBroadcast()).isTrue();
        }

        @Test
        @DisplayName("Saving the same text again writes nothing to the mentions")
        void identicalSync_writesNothing() throws Exception {
            // Arrange: a source with a ticket, a named user, an extra user and a user reached by a broadcast.
            CreatedTicket ticket = aTicket(author, "Unchanged");
            MentionSyncCommand command = aSave(author.user(),
                    entityToken(MentionEntityType.TICKET, ticket.id()) + " " + userToken(member.getId()),
                    List.of(admin.getId()), Set.of(owner.getId()));
            save(command);
            List<StoredMention> before = storedMentions();

            // Act: the same save runs again, its commit included, because Hibernate writes changes at the commit.
            List<String> statements = RequestStatements.ranBy(() -> {
                save(command);
                return null;
            });

            // Assert
            // The mentions were read, and not inserted, updated or deleted.
            assertThat(verbsOnMentions(statements)).containsOnly("select");
            // All four rows are the same, the time of their last change included.
            assertThat(before).hasSize(4);
            assertThat(storedMentions()).isEqualTo(before);
        }

        @Test
        @DisplayName("A mentioned ticket is stored with its key and title as label")
        void ticketMention_storesKeyAndTitle() throws Exception {
            // Arrange: a ticket on the author's board.
            CreatedTicket ticket = aTicket(author, "Rotate the signing keys");

            // Act: the author mentions it.
            save(aSave(author.user(), "See " + entityToken(MentionEntityType.TICKET, ticket.id())));

            // Assert: one row points to the ticket and shows the key, a space and the title.
            assertThat(storedMentions()).hasSize(1);
            StoredMention mention = storedMentions().getFirst();
            assertThat(mention.targetType()).isEqualTo(MentionEntityType.TICKET);
            assertThat(mention.targetId()).isEqualTo(ticket.id());
            assertThat(mention.label()).isEqualTo(ticket.key() + " Rotate the signing keys");
        }

        @ParameterizedTest(name = "text: {0}")
        @NullAndEmptySource
        @DisplayName("Without a text, every row that came from the text goes and an extra user given again stays")
        void emptyText_removesTheRowsOfTheText(String emptyText) {
            // Arrange: the text names the member and the owner, and the admin is given beside it.
            save(aSave(author.user(), userToken(member.getId()) + " " + userToken(owner.getId()),
                    List.of(admin.getId()), Set.of()));
            List<StoredMention> before = storedMentions();

            // Act: the source is saved without a text, with the admin given again.
            save(aSave(author.user(), emptyText, List.of(admin.getId()), Set.of()));

            // Assert
            // All three were stored, the admin last.
            assertThat(before).extracting(StoredMention::targetId)
                    .containsExactly(member.getId(), owner.getId(), admin.getId());
            // Only the admin's row is left, and it is the one from before.
            assertThat(storedMentions()).extracting(StoredMention::id).containsExactly(before.get(2).id());
        }

        @Test
        @DisplayName("A call outside a transaction is refused and stores nothing")
        void callOutsideATransaction_isRefused() {
            // Arrange: a source that mentions the member.
            MentionSyncCommand command = aSave(author.user(), userToken(member.getId()));

            // Act, Assert: the sync is called without the transaction of a save.
            assertThatThrownBy(() -> mentionService.syncMentions(command))
                    .isInstanceOf(IllegalTransactionStateException.class);
            assertThat(storedMentions()).isEmpty();
        }

        @Test
        @DisplayName("When the save fails after the sync, the mentions are as they were")
        void failedSave_leavesTheMentionsAsTheyWere() {
            // Arrange: the source mentions the admin and then the member.
            save(aSave(author.user(), userToken(admin.getId()) + " " + userToken(member.getId())));
            List<StoredMention> before = storedMentions();
            IllegalStateException failure = new IllegalStateException("the save failed");

            // Act, Assert: a save that removes the member, moves the admin and adds the owner fails at its end.
            assertThatThrownBy(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult((TransactionStatus transaction) -> {
                        mentionService.syncMentions(
                                aSave(author.user(), userToken(owner.getId()) + " " + userToken(admin.getId())));
                        transaction.flush();
                        // The changes had reached the database, so there is something to undo.
                        assertThat(storedMentions()).extracting(StoredMention::targetId)
                                .containsExactly(owner.getId(), admin.getId());
                        throw failure;
                    })).isSameAs(failure);

            // Assert: the committed rows are the same as before the failed save.
            assertThat(before).hasSize(2);
            assertThat(storedMentions()).isEqualTo(before);
        }

        @Test
        @DisplayName("Two saves of one source at the same time both succeed, and the text of the last one wins")
        void twoSavesAtOnce_bothSucceedAndTheLastTextWins() throws Exception {
            // Arrange: both texts name the member; the first also names the owner and the second the admin.
            MentionSyncCommand firstSave =
                    aSave(author.user(), userToken(owner.getId()) + " " + userToken(member.getId()));
            MentionSyncCommand secondSave = aSave(admin, userToken(member.getId()) + " " + userToken(admin.getId()));
            CountDownLatch firstMayCommit = new CountDownLatch(1);
            CompletableFuture<Integer> firstBackend = new CompletableFuture<>();
            ExecutorService pool = Executors.newFixedThreadPool(2);

            // Act
            try {
                // The first save writes its rows and stays open, so nobody else sees them yet.
                Future<?> first = pool.submit(() -> new TransactionTemplate(transactionManager)
                        .executeWithoutResult((TransactionStatus transaction) -> {
                            mentionService.syncMentions(firstSave);
                            transaction.flush();
                            firstBackend.complete(
                                    jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
                            awaitOrFail(firstMayCommit);
                        }));
                int firstSession = firstBackend.get(30, TimeUnit.SECONDS);
                // The second save starts and waits for the first one.
                Future<?> second = pool.submit(() -> save(secondSave));
                awaitSourceLockHeldBy(firstSession);
                // The first save commits, which lets the second one go on; a failure of either surfaces here.
                firstMayCommit.countDown();
                first.get(30, TimeUnit.SECONDS);
                second.get(30, TimeUnit.SECONDS);
            } finally {
                // Never leave a transaction open or a thread running, also when a step above failed.
                firstMayCommit.countDown();
                pool.shutdownNow();
            }

            // Assert
            // The rows equal the text of the second save.
            List<StoredMention> mentions = storedMentions();
            assertThat(mentions).extracting(StoredMention::targetId).containsExactly(member.getId(), admin.getId());
            // The member's row is the one the first save made; the second save only added the admin's.
            assertThat(mentions).extracting(StoredMention::createdById)
                    .containsExactly(author.user().getId(), admin.getId());
        }

        @Test
        @DisplayName("A newly named board member is told once in the inbox, and the author who names themself is not")
        void newlyNamedReader_isToldAndTheAuthorIsNot() throws Exception {
            // Arrange: the author's ticket, on a board the member has joined.
            CreatedTicket ticket = aTicketTheMemberCanRead("Rotate the keys");

            // Act: the author names the member and themself in the ticket.
            save(aSave(author.user(), userToken(member.getId()) + " " + userToken(author.user().getId())));

            // Assert
            // Both are stored as mentioned.
            assertThat(storedMentions()).extracting(StoredMention::targetId)
                    .containsExactly(member.getId(), author.user().getId());
            // The only notification of the organization is the member's, and it names and opens the ticket.
            InboxRow memberNotice = new InboxRow(member.getId(), author.user().getId(), "KAZAN", "MENTIONED",
                    ticket.key() + " Rotate the keys", "/ticket/" + ticket.key());
            Awaitility.await().atMost(Duration.ofSeconds(10))
                    .untilAsserted(() -> assertThat(inboxRows()).containsExactly(memberNotice));
        }

        @Test
        @DisplayName("Saving the same text again tells nobody a second time")
        void identicalSave_tellsNobodyAgain() throws Exception {
            // Arrange: the member was named in a ticket they can read, and has been told.
            aTicketTheMemberCanRead("Told once");
            MentionSyncCommand command = aSave(author.user(), userToken(member.getId()));
            save(command);
            Awaitility.await().atMost(Duration.ofSeconds(10))
                    .untilAsserted(() -> assertThat(inboxRows()).hasSize(1));

            // Act: the author saves the same text again.
            save(command);

            // Assert: for two seconds, the first notification stays the only one.
            Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5))
                    .untilAsserted(() -> assertThat(inboxRows()).hasSize(1));
        }
    }

    // A save of the source whose mentions all come from its text.
    private MentionSyncCommand aSave(User actor, String text) {
        return aSave(actor, text, List.of(), Set.of());
    }

    private MentionSyncCommand aSave(User actor, String text, List<UUID> extraUsers, Set<UUID> broadcastUsers) {
        return new MentionSyncCommand(tenant.organization().getId(), MentionEntityType.TICKET, sourceId,
                actor.getId(), text, extraUsers, broadcastUsers);
    }

    // Syncs in a transaction of its own and commits it, as an app does when it saves a source.
    private void save(MentionSyncCommand command) {
        new TransactionTemplate(transactionManager).executeWithoutResult(
                (TransactionStatus transaction) -> mentionService.syncMentions(command));
    }

    // Saves a source that mentions one user, and returns the row it got.
    private List<StoredMention> aSourceMentioning(User mentioned, MentionEntityType sourceType, UUID source,
                                                  Tenant organization, User actor) {
        save(new MentionSyncCommand(organization.organization().getId(), sourceType, source, actor.getId(),
                userToken(mentioned.getId()), List.of(), Set.of()));
        return storedMentions(organization, sourceType, source);
    }

    private List<StoredMention> storedMentions() {
        return storedMentions(tenant, MentionEntityType.TICKET, sourceId);
    }

    // The rows of a source, tickets before users and each type by position.
    private List<StoredMention> storedMentions(Tenant organization, MentionEntityType sourceType, UUID source) {
        return jdbcTemplate.query("SELECT m.* FROM shrine.entity_mentions m WHERE m.organization_id = ? "
                + "AND m.source_type = ? AND m.source_id = ? ORDER BY m.target_type, m.position",
                (ResultSet row, int rowNumber) -> new StoredMention(
                        row.getObject("id", UUID.class),
                        MentionEntityType.valueOf(row.getString("target_type")),
                        row.getObject("target_id", UUID.class),
                        row.getString("target_label"),
                        row.getInt("position"),
                        row.getBoolean("via_broadcast"),
                        row.getObject("created_by_id", UUID.class),
                        row.getTimestamp("created_at").toInstant(),
                        row.getTimestamp("updated_at").toInstant()),
                organization.organization().getId(), sourceType.name(), source);
    }

    // The first word of every statement that names the mentions table: select, insert, update or delete.
    private static List<String> verbsOnMentions(List<String> statements) {
        List<String> verbs = new ArrayList<>();
        // Statements on other tables say nothing about the mentions.
        for (String statement : statements) {
            if (statement.contains("entity_mentions")) {
                verbs.add(statement.trim().split("\\s+")[0].toLowerCase(Locale.ROOT));
            }
        }
        return verbs;
    }

    // A ticket on a new board, whose creator is its only member.
    private CreatedTicket aTicket(Person creator, String title) throws Exception {
        String prefix = "M" + uniqueSuffix().substring(0, 8).toUpperCase(Locale.ROOT);
        String boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), creator.jwt(),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        String sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"),
                        creator.jwt(), "{\"name\":\"Sprint\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        MvcResult ticket = mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), creator.jwt(),
                        "{\"title\":\"" + title + "\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\","
                                + "\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn();
        return new CreatedTicket(UUID.fromString(read(ticket, "$.data.id")), read(ticket, "$.data.key"));
    }

    // Makes a ticket of the author the saved source, and lets the member join its board.
    private CreatedTicket aTicketTheMemberCanRead(String title) throws Exception {
        CreatedTicket ticket = aTicket(author, title);
        sourceId = ticket.id();
        jdbcTemplate.update("INSERT INTO kazan.board_members (id, role, board_id, user_id) "
                + "SELECT gen_random_uuid(), 'VIEWER'::kazan_board_member_role_enum, t.board_id, ? "
                + "FROM kazan.tickets t WHERE t.id = ?", member.getId(), ticket.id());
        return ticket;
    }

    // Every inbox notification of the test organization, whoever got it.
    private List<InboxRow> inboxRows() {
        return jdbcTemplate.query("SELECT n.* FROM shrine.inbox_notifications n WHERE n.organization_id = ?",
                (ResultSet row, int rowNumber) -> new InboxRow(
                        row.getObject("recipient_id", UUID.class),
                        row.getObject("actor_id", UUID.class),
                        row.getString("app"),
                        row.getString("kind"),
                        row.getString("subject"),
                        row.getString("path")),
                tenant.organization().getId());
    }

    // Takes Kazan away from everyone but the owners of the test organization.
    private void closeKazan() {
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE WHERE organization_id = ? "
                + "AND app = 'KAZAN'::shrine_app_grant_app_enum", tenant.organization().getId());
    }

    // Waits until another save waits for the source lock that the given database session holds.
    private void awaitSourceLockHeldBy(int holderBackend) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        // Ask again until the wait shows, because the other save needs a moment to reach the lock.
        while (count("SELECT count(*) FROM pg_stat_activity WHERE wait_event = 'advisory' "
                + "AND ? = ANY (pg_blocking_pids(pid))", holderBackend) == 0) {
            assertThat(System.nanoTime()).as("a save waits for the source lock").isLessThan(deadline);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        }
    }

    // Holds a transaction open until the test releases it, at most a minute.
    private static void awaitOrFail(CountDownLatch latch) {
        try {
            // Without a release the test has gone wrong, so the held save fails instead of committing.
            if (!latch.await(60, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the test never released its transaction");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
