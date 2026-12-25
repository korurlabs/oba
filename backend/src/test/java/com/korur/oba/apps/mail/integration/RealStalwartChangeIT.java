package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Changing mail on a real Stalwart")
class RealStalwartChangeIT extends AbstractRealStalwartIT {

    private static final String AYLA = RealStalwartServer.AYLA;

    @ParameterizedTest
    @EnumSource(value = MailboxFolder.class, names = {"LATER", "ARCHIVE", "BLOCKED"})
    @DisplayName("A mail moves to a folder, also one the mailbox did not have yet, and back on undo")
    void moveAndUndo(MailboxFolder folder) throws IOException {
        // Arrange: a mail in the inbox.
        MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Move to " + folder, "\nHi\n");

        // Act: move it.
        String undoToken = bench.changeService.moveMail(row.id(), folder).undoToken();
        int inFolder = find(MailboxView.valueOf(folder.name()), row.subject()).size();
        int inInbox = find(MailboxView.INBOX, row.subject()).size();
        bench.changeService.undoChange(undoToken);

        // Assert: there, then back, and the same undo again changes nothing.
        assertThat(inFolder).isEqualTo(1);
        assertThat(inInbox).isZero();
        assertThat(find(MailboxView.INBOX, row.subject())).hasSize(1);
        bench.changeService.undoChange(undoToken);
        assertThat(find(MailboxView.INBOX, row.subject())).hasSize(1);
    }

    @Test
    @DisplayName("Two mails archived at once make one archive, when the mailbox had none yet")
    void firstArchive_isMadeOnce() throws Exception {
        // Arrange: somebody new with two mails.
        String finn = "finn@" + RealStalwartServer.DOMAIN;
        bench.managementClient.createAccount(bench.managementClient.findDomainId(RealStalwartServer.DOMAIN), "finn",
                "Finn");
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
    @DisplayName("A deleted mail is in the bin, stays there when it is deleted again, and comes back")
    void deleteAndUndo() throws IOException {
        // Arrange: a mail in the inbox.
        MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Delete me", "\nHi\n");

        // Act: delete it.
        String undoToken = bench.changeService.deleteMail(row.id()).undoToken();
        assertThat(find(MailboxView.TRASH, "Delete me")).hasSize(1);
        assertThat(bench.queryService.getMail(row.id(), false, ZoneOffset.UTC).row().folder())
                .isEqualTo(MailboxFolder.TRASH);
        assertThatThrownBy(() -> bench.changeService.deleteMail(row.id())).isInstanceOf(ValidationException.class);
        assertThat(find(MailboxView.TRASH, "Delete me")).hasSize(1);
        bench.changeService.undoChange(undoToken);
        assertThat(find(MailboxView.INBOX, "Delete me")).hasSize(1);
        bench.changeService.deleteMail(row.id());
        bench.changeService.moveMail(row.id(), MailboxFolder.INBOX);

        // Assert: back where it was.
        assertThat(find(MailboxView.INBOX, "Delete me")).hasSize(1);
        assertThat(find(MailboxView.TRASH, "Delete me")).isEmpty();
    }

    private static long listUnread(String subject) {
        MailboxMessageQueryRequest query = new MailboxMessageQueryRequest();
        query.setView(MailboxView.INBOX);
        query.setUnreadOnly(true);
        query.setLimit(100);
        return bench.queryService.listMail(query).items().stream()
                .filter(mail -> subject.equals(mail.subject())).count();
    }

    @Test
    @DisplayName("Reading marks a mail, lowers the count, and undo takes both back")
    void readAndUndo() throws IOException {
        // Arrange: an unread mail.
        MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Read me", "\nHi\n");
        int unread = bench.queryService.countMail().inbox();

        // Act: mark it read.
        String undoToken = bench.changeService.markRead(row.id()).undoToken();
        int after = bench.queryService.countMail().inbox();
        boolean isUnread = find(MailboxView.INBOX, "Read me").getFirst().isUnread();
        long unreadWhileRead = listUnread("Read me");
        bench.changeService.undoChange(undoToken);

        // Assert: read, then unread again.
        assertThat(after).isEqualTo(unread - 1);
        assertThat(isUnread).isFalse();
        assertThat(unreadWhileRead).isZero();
        assertThat(listUnread("Read me")).isEqualTo(1);
        assertThat(bench.queryService.countMail().inbox()).isEqualTo(unread);
        assertThat(find(MailboxView.INBOX, "Read me").getFirst().isUnread()).isTrue();
    }

    @Test
    @DisplayName("A member reads, files and deletes mail of a shared mailbox, and undoes it")
    void sharedMailboxChanges() throws IOException {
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
    void staleUndo() throws IOException {
        // Arrange: archived and then blocked.
        MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Stale", "\nHi\n");
        String first = bench.changeService.moveMail(row.id(), MailboxFolder.ARCHIVE).undoToken();
        bench.changeService.moveMail(row.id(), MailboxFolder.BLOCKED);

        // Act and Assert: the first undo is too late.
        assertThatThrownBy(() -> bench.changeService.undoChange(first)).isInstanceOf(NotFoundException.class);
        assertThat(find(MailboxView.BLOCKED, "Stale")).hasSize(1);
    }

    private static MailboxMessageResponse open(String mailId) {
        return bench.queryService.getMail(mailId, true, ZoneOffset.UTC);
    }

    private static void assertTextOnly(String mailId, MailboxFolder folder, String attachmentId) {
        MailboxMessageResponse mail = open(mailId);
        assertThat(mail.row().folder()).isEqualTo(folder);
        assertThat(mail.row().blocked()).isTrue();
        assertThat(mail.text()).isEqualTo("Pay now");
        assertThat(mail.html()).isNull();
        assertThat(mail.attachments()).isEmpty();
        assertThatThrownBy(() -> bench.queryService.openAttachment(mailId, attachmentId))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> bench.queryService.describeAttachment(mailId, attachmentId))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("A blocked mail stays blocked in the bin, over a restart, and leaves it for Blocked only")
    void blockedMailInTheBin() throws IOException, InterruptedException {
        // Arrange: a mail with HTML and a file, put in Blocked.
        MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Bad invoice", """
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
        MailboxMessageResponse before = open(row.id());
        String attachmentId = before.attachments().getFirst().id();
        assertThat(before.row().blocked()).isFalse();
        bench.changeService.moveMail(row.id(), MailboxFolder.BLOCKED);
        assertTextOnly(row.id(), MailboxFolder.BLOCKED, attachmentId);

        // Act and Assert: deleted, it is marked in the list and in the mail; the undo takes the mark away.
        String undoToken = bench.changeService.deleteMail(row.id()).undoToken();
        assertThat(find(MailboxView.TRASH, "Bad invoice").getFirst().blocked()).isTrue();
        assertTextOnly(row.id(), MailboxFolder.TRASH, attachmentId);
        bench.changeService.undoChange(undoToken);
        assertThat(find(MailboxView.BLOCKED, "Bad invoice")).hasSize(1);
        assertThat(stored(AYLA, row.id(), "keywords").path("keywords").has("oba-blocked")).isFalse();

        // Act and Assert: the mark is still there after a restart, and the filter was only taught that it is spam.
        bench.changeService.deleteMail(row.id());
        assertThat(server.taughtAsSpam("Bad invoice")).isNotEmpty().containsOnly(true);
        assertTextOnly(row.id(), MailboxFolder.TRASH, attachmentId);

        // Act and Assert: asked for the inbox, it goes to Blocked; from there the user can let it through.
        bench.changeService.moveMail(row.id(), MailboxFolder.INBOX);
        assertThat(find(MailboxView.INBOX, "Bad invoice")).isEmpty();
        assertTextOnly(row.id(), MailboxFolder.BLOCKED, attachmentId);
        bench.changeService.moveMail(row.id(), MailboxFolder.INBOX);
        assertThat(open(row.id()).html()).contains("Pay");
        bench.changeService.deleteMail(row.id());
        assertThat(open(row.id()).row().blocked()).isFalse();
        assertThat(open(row.id()).attachments()).hasSize(1);
    }

    @Test
    @DisplayName("A mail the server took for spam itself and the user let through is no blocked one in the bin")
    void letThroughMail() throws IOException, InterruptedException {
        // Arrange: the server's own mark on a mail in the inbox.
        MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Fine after all", "\nHi\n");
        server.jmap(server.issuer.token(AYLA), MAIL, "Email/set", Map.of("accountId", accountId(AYLA), "update",
                Map.of(row.id().substring(row.id().indexOf('.') + 1), Map.of("keywords/$junk", true))));

        // Act
        bench.changeService.deleteMail(row.id());

        // Assert
        assertThat(find(MailboxView.TRASH, "Fine after all").getFirst().blocked()).isFalse();
    }
}
