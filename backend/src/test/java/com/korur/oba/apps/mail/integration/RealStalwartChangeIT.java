package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// 3. Java SDK
import java.io.IOException;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

// 4. Internal
import com.korur.oba.apps.mail.dto.request.MailboxMessageQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

import static com.korur.oba.apps.mail.integration.RealStalwartServer.AYLA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Changing mail on a real Stalwart")
class RealStalwartChangeIT extends AbstractRealStalwartIT {


    private static int countUnread(String subject) {
        MailboxMessageQueryRequest query = new MailboxMessageQueryRequest();
        query.setView(MailboxView.INBOX);
        query.setUnreadOnly(true);
        query.setLimit(100);
        int unread = 0;
        for (MailboxMessageSummaryResponse mail : bench.queryService.listMail(query).items()) {
            if (subject.equals(mail.subject())) {
                unread++;
            }
        }
        return unread;
    }

    private static MailboxMessageResponse open(String mailId) {
        return bench.queryService.getMail(mailId, true, ZoneOffset.UTC);
    }

    private static void assertTextOnly(String mailId, MailboxFolder folder, String attachmentId) {
        MailboxMessageResponse mail = open(mailId);
        assertThat(mail.row().folder()).isEqualTo(folder);
        assertThat(mail.row().isBlocked()).isTrue();
        assertThat(mail.text()).isEqualTo("Pay now");
        assertThat(mail.html()).isNull();
        assertThat(mail.attachments()).isEmpty();
        assertThatThrownBy(() -> bench.queryService.openAttachment(mailId, attachmentId))
                .isInstanceOf(ValidationException.class);
    }

    /** A mail with HTML and a file, which Ayla put in Blocked, and the id of its file. */
    private record BlockedMail(String mailId, String attachmentId) {
    }

    private static BlockedMail receiveBlocked(String subject) throws IOException {
        MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, subject, """
                MIME-Version: 1.0
                Content-Type: multipart/mixed; boundary=m

                --m
                Content-Type: multipart/alternative; boundary=a

                --a
                Content-Type: text/plain

                Pay now
                --a
                Content-Type: text/html

                <p>Pay <a href="https://bad.example">now</a></p>
                --a--
                --m
                Content-Type: application/pdf
                Content-Disposition: attachment; filename=invoice.pdf

                content
                --m--
                """);
        String attachmentId = open(row.id()).attachments().getFirst().id();
        bench.changeService.moveMail(row.id(), MailboxFolder.BLOCKED);
        return new BlockedMail(row.id(), attachmentId);
    }

    @Nested
    @DisplayName("moveMail: another folder")
    class MoveMail {

        @ParameterizedTest
        @EnumSource(value = MailboxFolder.class, names = {"LATER", "ARCHIVE", "BLOCKED"})
        @DisplayName("A mail moves to a folder, also to one the mailbox did not have yet")
        void movedMail_isInTheFolder(MailboxFolder folder) throws IOException {
            // Arrange: a mail in the inbox.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Move to " + folder, "\nHi\n");

            // Act: move it.
            bench.changeService.moveMail(row.id(), folder);

            // Assert: there, and not in the inbox any more.
            assertThat(find(MailboxView.valueOf(folder.name()), row.subject())).hasSize(1);
            assertThat(find(MailboxView.INBOX, row.subject())).isEmpty();
        }

        @Test
        @DisplayName("Two mails archived at once make one archive, when the mailbox had none yet")
        void firstArchive_isMadeOnce() throws Exception {
            // Arrange: somebody new with two mails.
            String finn = "finn@" + RealStalwartServer.DOMAIN;
            String domainId = bench.managementClient.findDomainId(RealStalwartServer.DOMAIN);
            bench.managementClient.changeAccess(bench.managementClient.createAccount(domainId, "finn", "Finn"), false);
            signIn(finn);
            String first = receive(MailboxView.INBOX, finn, "First of two", "\nHi\n").id();
            String second = receive(MailboxView.INBOX, finn, "Second of two", "\nHi\n").id();

            // Act: archive both at the same moment, each from its own request.
            CyclicBarrier start = new CyclicBarrier(2);
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                List<Future<Void>> moves = new ArrayList<>();
                for (String mailId : List.of(first, second)) {
                    RealStalwartBench request = new RealStalwartBench(server);
                    moves.add(pool.submit(() -> {
                        request.signIn(server.issuer.token(finn), finn, finn);
                        start.await();
                        request.changeService.moveMail(mailId, MailboxFolder.ARCHIVE);
                        return null;
                    }));
                }
                for (Future<Void> move : moves) {
                    move.get();
                }
            }

            // Assert: both are in it.
            assertThat(bench.list(MailboxView.ARCHIVE, null)).hasSize(2);
        }

        @Test
        @DisplayName("A mail in the bin can be moved out of it")
        void mailInTheBin_canBeMovedOut() throws IOException {
            // Arrange: a deleted mail.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Move me out", "\nHi\n");
            bench.changeService.deleteMail(row.id());

            // Act: move it to the inbox.
            bench.changeService.moveMail(row.id(), MailboxFolder.INBOX);

            // Assert: in the inbox only.
            assertThat(find(MailboxView.INBOX, "Move me out")).hasSize(1);
            assertThat(find(MailboxView.TRASH, "Move me out")).isEmpty();
        }

        @Test
        @DisplayName("A mail in Blocked shows its text only, and its file cannot be opened")
        void blockedMail_showsItsTextOnly() throws IOException {
            // Act: block a mail with HTML and a file.
            BlockedMail mail = receiveBlocked("Blocked invoice");

            // Assert: nothing in it can do harm.
            assertTextOnly(mail.mailId(), MailboxFolder.BLOCKED, mail.attachmentId());
        }

        @Test
        @DisplayName("A blocked mail leaves the bin for Blocked, also when it is moved to the inbox")
        void blockedMailInTheBin_goesToBlocked() throws IOException {
            // Arrange: a blocked mail in the bin.
            BlockedMail mail = receiveBlocked("Moved invoice");
            bench.changeService.deleteMail(mail.mailId());

            // Act: ask for the inbox.
            bench.changeService.moveMail(mail.mailId(), MailboxFolder.INBOX);

            // Assert: not there.
            assertThat(find(MailboxView.INBOX, "Moved invoice")).isEmpty();
            assertTextOnly(mail.mailId(), MailboxFolder.BLOCKED, mail.attachmentId());
        }

        @Test
        @DisplayName("A mail the user lets through from Blocked is whole again, and no blocked one in the bin")
        void mailLetThrough_isWholeAgain() throws IOException {
            // Arrange: a mail in Blocked.
            BlockedMail mail = receiveBlocked("Fine invoice");

            // Act: let it through, look at it, and delete it.
            bench.changeService.moveMail(mail.mailId(), MailboxFolder.INBOX);
            MailboxMessageResponse shown = open(mail.mailId());
            bench.changeService.deleteMail(mail.mailId());
            MailboxMessageResponse deleted = open(mail.mailId());

            // Assert: with its HTML and its file.
            assertThat(shown.html()).contains("Pay");
            assertThat(deleted.row().isBlocked()).isFalse();
            assertThat(deleted.attachments()).hasSize(1);
        }
    }

    @Nested
    @DisplayName("deleteMail: into the bin")
    class DeleteMail {

        @Test
        @DisplayName("A deleted mail is in the bin")
        void deletedMail_isInTheBin() throws IOException {
            // Arrange: a mail in the inbox.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Delete me", "\nHi\n");

            // Act: delete it.
            bench.changeService.deleteMail(row.id());

            // Assert: in the list and in the mail itself.
            assertThat(find(MailboxView.INBOX, "Delete me")).isEmpty();
            assertThat(find(MailboxView.TRASH, "Delete me")).hasSize(1);
            assertThat(open(row.id()).row().folder()).isEqualTo(MailboxFolder.TRASH);
        }

        @Test
        @DisplayName("A mail in the bin cannot be deleted again, and stays there")
        void mailInTheBin_isNotDeletedAgain() throws IOException {
            // Arrange: a deleted mail.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Delete me twice", "\nHi\n");
            bench.changeService.deleteMail(row.id());

            // Act and Assert: refused, and nothing is lost.
            assertThatThrownBy(() -> bench.changeService.deleteMail(row.id())).isInstanceOf(ValidationException.class);
            assertThat(find(MailboxView.TRASH, "Delete me twice")).hasSize(1);
        }

        @Test
        @DisplayName("A blocked mail stays blocked in the bin")
        void blockedMail_staysBlockedInTheBin() throws IOException {
            // Arrange: a mail in Blocked.
            BlockedMail mail = receiveBlocked("Binned invoice");

            // Act: delete it.
            bench.changeService.deleteMail(mail.mailId());

            // Assert: marked in the list, and text only.
            assertThat(find(MailboxView.TRASH, "Binned invoice").getFirst().isBlocked()).isTrue();
            assertTextOnly(mail.mailId(), MailboxFolder.TRASH, mail.attachmentId());
        }

        @Test
        @DisplayName("Deleting a blocked mail teaches the spam filter nothing else, and the mark outlives a restart")
        void deletedBlockedMail_isStillSpam() throws IOException, InterruptedException {
            // Arrange: a mail in Blocked.
            BlockedMail mail = receiveBlocked("Taught invoice");

            // Act: delete it, and look at what the filter learned, which restarts the server.
            bench.changeService.deleteMail(mail.mailId());
            List<Boolean> lessons = server.taughtAsSpam("Taught invoice");

            // Assert: spam every time, and still marked.
            assertThat(lessons).isNotEmpty().containsOnly(true);
            assertTextOnly(mail.mailId(), MailboxFolder.TRASH, mail.attachmentId());
        }

        @Test
        @DisplayName("A mail the server took for spam itself and the user let through is no blocked one in the bin")
        void mailTheServerTookForSpam_isNotBlocked() throws IOException, InterruptedException {
            // Arrange: the server's own mark on a mail in the inbox.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Fine after all", "\nHi\n");
            server.jmap(server.issuer.token(AYLA), MAIL, "Email/set", Map.of("accountId", accountId(AYLA), "update",
                    Map.of(row.id().substring(row.id().indexOf('.') + 1), Map.of("keywords/$junk", true))));

            // Act: delete it.
            bench.changeService.deleteMail(row.id());

            // Assert: the bin does not show it as a mail the user blocked.
            assertThat(find(MailboxView.TRASH, "Fine after all").getFirst().isBlocked()).isFalse();
        }
    }

    @Nested
    @DisplayName("markRead: read and unread")
    class MarkRead {

        @Test
        @DisplayName("Reading marks a mail and lowers the count")
        void readMail_lowersTheCount() throws IOException {
            // Arrange: an unread mail.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Read me", "\nHi\n");
            int unread = bench.queryService.countMail().inbox();

            // Act: mark it read.
            bench.changeService.markRead(row.id());

            // Assert: read, not among the unread ones, and counted no more.
            assertThat(find(MailboxView.INBOX, "Read me").getFirst().isUnread()).isFalse();
            assertThat(countUnread("Read me")).isZero();
            assertThat(bench.queryService.countMail().inbox()).isEqualTo(unread - 1);
        }
    }

    @Nested
    @DisplayName("undoChange: back to what it was")
    class UndoChange {

        @Test
        @DisplayName("Undo brings a moved mail back to the inbox, and the same undo again changes nothing")
        void movedMail_comesBack() throws IOException {
            // Arrange: an archived mail.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Back from the archive", "\nHi\n");
            String undoToken = bench.changeService.moveMail(row.id(), MailboxFolder.ARCHIVE).undoToken();

            // Act: undo it twice, because an answer can get lost.
            bench.changeService.undoChange(undoToken);
            bench.changeService.undoChange(undoToken);

            // Assert: in the inbox only.
            assertThat(find(MailboxView.INBOX, "Back from the archive")).hasSize(1);
            assertThat(find(MailboxView.ARCHIVE, "Back from the archive")).isEmpty();
        }

        @Test
        @DisplayName("Undo makes a mail that was read unread again, and counts it")
        void readMail_isUnreadAgain() throws IOException {
            // Arrange: a mail that was read.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Unread me", "\nHi\n");
            int unread = bench.queryService.countMail().inbox();
            String undoToken = bench.changeService.markRead(row.id()).undoToken();

            // Act: undo it.
            bench.changeService.undoChange(undoToken);

            // Assert: unread, and counted as before.
            assertThat(find(MailboxView.INBOX, "Unread me").getFirst().isUnread()).isTrue();
            assertThat(countUnread("Unread me")).isEqualTo(1);
            assertThat(bench.queryService.countMail().inbox()).isEqualTo(unread);
        }

        @Test
        @DisplayName("Undo brings a deleted mail back to where it was")
        void deletedMail_comesBack() throws IOException {
            // Arrange: a deleted mail.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Bring me back", "\nHi\n");
            String undoToken = bench.changeService.deleteMail(row.id()).undoToken();

            // Act: undo it.
            bench.changeService.undoChange(undoToken);

            // Assert: in the inbox only.
            assertThat(find(MailboxView.INBOX, "Bring me back")).hasSize(1);
            assertThat(find(MailboxView.TRASH, "Bring me back")).isEmpty();
        }

        @Test
        @DisplayName("Undo brings a deleted blocked mail back to Blocked, without the mark it had in the bin")
        void deletedBlockedMail_goesBackToBlocked() throws IOException, InterruptedException {
            // Arrange: a blocked mail in the bin.
            BlockedMail mail = receiveBlocked("Undone invoice");
            String undoToken = bench.changeService.deleteMail(mail.mailId()).undoToken();

            // Act: undo it.
            bench.changeService.undoChange(undoToken);

            // Assert: the folder says it again, so the mark is gone.
            assertThat(find(MailboxView.BLOCKED, "Undone invoice")).hasSize(1);
            assertThat(stored(AYLA, mail.mailId(), "keywords").path("keywords").has("oba-blocked")).isFalse();
        }

        @Test
        @DisplayName("A member reads, files and deletes mail of a shared mailbox, and undoes it")
        void changesInASharedMailbox_areUndone() throws IOException {
            // Arrange: a mail to info.
            MailboxMessageSummaryResponse row = receive(MailboxView.INFO, "info@test.example", "Shared", "\nHi\n");

            // Act and Assert: each change and its undo.
            bench.changeService.undoChange(bench.changeService.markRead(row.id()).undoToken());
            bench.changeService.undoChange(bench.changeService.moveMail(row.id(), MailboxFolder.ARCHIVE).undoToken());
            bench.changeService.undoChange(bench.changeService.deleteMail(row.id()).undoToken());
            assertThat(find(MailboxView.INFO, "Shared")).hasSize(1);
        }

        @Test
        @DisplayName("A mail that was moved on since is not pulled back by an older undo")
        void mailMovedOnSince_isNotPulledBack() throws IOException {
            // Arrange: archived and then blocked.
            MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Stale", "\nHi\n");
            String first = bench.changeService.moveMail(row.id(), MailboxFolder.ARCHIVE).undoToken();
            bench.changeService.moveMail(row.id(), MailboxFolder.BLOCKED);

            // Act and Assert: the first undo is too late.
            assertThatThrownBy(() -> bench.changeService.undoChange(first)).isInstanceOf(NotFoundException.class);
            assertThat(find(MailboxView.BLOCKED, "Stale")).hasSize(1);
        }
    }
}
