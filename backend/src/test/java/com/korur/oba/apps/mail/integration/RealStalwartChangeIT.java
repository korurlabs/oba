package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// 3. Java SDK
import java.io.IOException;

// 4. Internal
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

        // Assert: there, then back, and the undo works once.
        assertThat(inFolder).isEqualTo(1);
        assertThat(inInbox).isZero();
        assertThat(find(MailboxView.INBOX, row.subject())).hasSize(1);
        assertThatThrownBy(() -> bench.changeService.undoChange(undoToken)).isInstanceOf(NotFoundException.class);
    }

    @Test
    @DisplayName("A deleted mail is in the bin, stays there when it is deleted again, and comes back")
    void deleteAndUndo() throws IOException {
        // Arrange: a mail in the inbox.
        MailboxMessageSummaryResponse row = receive(MailboxView.INBOX, AYLA, "Delete me", "\nHi\n");

        // Act: delete it.
        String undoToken = bench.changeService.deleteMail(row.id()).undoToken();
        assertThat(find(MailboxView.TRASH, "Delete me")).hasSize(1);
        assertThat(bench.queryService.getMail(row.id(), false).row().folder()).isEqualTo(MailboxFolder.TRASH);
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
        return bench.queryService.listMail(MailboxView.INBOX, null, true, null, 100).items().stream()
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
}
