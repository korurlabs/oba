package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.MailUndo;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Changing the user's mail")
class MailboxChangeServiceImplUnitTest {

    private static final String UPDATED = "{\"updated\":{\"m1\":null}}";

    private MailTestBench bench;
    private MailboxChangeServiceImpl service;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        service = bench.changeService;
        bench.stalwart.answerMethod("Email/set", UPDATED);
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private static String mailIn(String folderId, String keywords) {
        return "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"" + folderId + "\":true},\"keywords\":{" + keywords
                + "}}]}";
    }

    private JsonNode changeOfMail(int index) {
        return bench.stalwart.callsOf("Email/set").get(index).path("update").path("m1");
    }

    @Nested
    @DisplayName("Moving a mail")
    class MoveMail {

        @Test
        @DisplayName("It leaves its folder for the new one, and the undo brings it back")
        void move_canBeUndone() {
            // Arrange: a mail in the inbox, which is in Blocked once it was moved.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""), mailIn("f-junk", ""));

            // Act: move it, then undo that.
            String undoToken = service.moveMail("own.m1", MailboxFolder.BLOCKED).undoToken();
            service.undoChange(undoToken);

            // Assert: both changes replace every folder of the mail.
            assertThat(changeOfMail(0).toString()).isEqualTo("{\"mailboxIds\":{\"f-junk\":true}}");
            assertThat(changeOfMail(1).toString()).isEqualTo("{\"mailboxIds\":{\"f-inbox\":true}}");
        }

        @Test
        @DisplayName("A folder the mailbox does not have yet is created")
        void missingFolder_isCreated() {
            // Arrange: no archive yet.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""));
            bench.stalwart.answerMethod("Mailbox/set", "{\"created\":{\"folder\":{\"id\":\"f-new\"}}}");

            // Act: archive the mail.
            service.moveMail("own.m1", MailboxFolder.ARCHIVE);

            // Assert: the folder has the role, and the mail is in it.
            assertThat(bench.stalwart.callsOf("Mailbox/set").getFirst().path("create").path("folder").path("role")
                    .asString()).isEqualTo("archive");
            assertThat(changeOfMail(0).toString()).isEqualTo("{\"mailboxIds\":{\"f-new\":true}}");
        }

        @Test
        @DisplayName("Nothing is moved into Drafts, Sent or the bin")
        void foldersWithAMeaning_areRefused() {
            // Act and Assert: refused before the server is asked.
            for (MailboxFolder folder : List.of(MailboxFolder.DRAFTS, MailboxFolder.SENT, MailboxFolder.TRASH)) {
                assertThatThrownBy(() -> service.moveMail("own.m1", folder)).isInstanceOf(ValidationException.class);
            }
            assertThat(bench.stalwart.requests()).isEmpty();
        }

        @Test
        @DisplayName("A mail of a mailbox the user is not in cannot be moved")
        void foreignMail_isNotFound() {
            // Arrange: Berk is not in info.
            bench.signIn(MailTestBench.BERK);

            // Act and Assert: not found, and nothing changed.
            assertThatThrownBy(() -> service.moveMail("info.m1", MailboxFolder.ARCHIVE))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @Test
        @DisplayName("A change the server refuses is a failure, not a success")
        void refusedChange_fails() {
            // Arrange: the mailbox is full or read-only.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""));
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: the mail server's failure.
            assertThatThrownBy(() -> service.moveMail("own.m1", MailboxFolder.BLOCKED))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Deleting a mail")
    class DeleteMail {

        @Test
        @DisplayName("It goes to the trash, is never destroyed, and comes back with the undo")
        void delete_canBeUndone() {
            // Arrange: a mail in the inbox, then in the trash.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""), mailIn("f-trash", ""));

            // Act: delete it, then undo that.
            service.undoChange(service.deleteMail("own.m1").undoToken());

            // Assert: two moves, no destroy.
            assertThat(changeOfMail(0).toString()).isEqualTo("{\"mailboxIds\":{\"f-trash\":true}}");
            assertThat(changeOfMail(1).toString()).isEqualTo("{\"mailboxIds\":{\"f-inbox\":true}}");
            assertThat(bench.stalwart.callsOf("Email/set")).noneMatch(call -> call.has("destroy"));
        }

        @Test
        @DisplayName("A mail in the bin stays there when it is deleted again, and can be moved to the inbox")
        void mailInTheBin_isNeverDestroyed() {
            // Arrange: a mail that was deleted before.
            bench.stalwart.answerMethod("Email/get", mailIn("f-trash", ""));

            // Act and Assert: refused, and nothing changed.
            assertThatThrownBy(() -> service.deleteMail("own.m1")).isInstanceOf(ValidationException.class);
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();

            // Act and Assert: moved back.
            service.moveMail("own.m1", MailboxFolder.INBOX);
            assertThat(changeOfMail(0).toString()).isEqualTo("{\"mailboxIds\":{\"f-inbox\":true}}");
        }
    }

    @Nested
    @DisplayName("A blocked mail and the bin")
    class BlockedMail {

        private static final String MARK = "\"oba-blocked\":true";

        @Test
        @DisplayName("It is marked in the change that deletes it, and the undo takes the mark away")
        void delete_marksIt() {
            // Arrange: a mail in Blocked, then in the trash.
            bench.stalwart.answerMethod("Email/get", mailIn("f-junk", ""), mailIn("f-trash", MARK));

            // Act: delete it, then undo that.
            service.undoChange(service.deleteMail("own.m1").undoToken());

            // Assert: folder and mark change together, both ways.
            assertThat(changeOfMail(0).path("mailboxIds").toString()).isEqualTo("{\"f-trash\":true}");
            assertThat(changeOfMail(0).path("keywords/oba-blocked").asBoolean()).isTrue();
            assertThat(changeOfMail(1).path("mailboxIds").toString()).isEqualTo("{\"f-junk\":true}");
            assertThat(changeOfMail(1).path("keywords/oba-blocked").isNull()).isTrue();
        }

        @Test
        @DisplayName("Out of the bin it goes to Blocked, also when the inbox was asked for, and the undo marks it again")
        void moveBack_goesToBlocked() {
            for (MailboxFolder folder : List.of(MailboxFolder.INBOX, MailboxFolder.LATER, MailboxFolder.ARCHIVE)) {
                // Arrange: a blocked mail in the trash, then back in Blocked.
                bench.stalwart.answerMethod("Email/get", mailIn("f-trash", MARK), mailIn("f-junk", ""));
                int earlier = bench.stalwart.callsOf("Email/set").size();

                // Act: move it, then undo that.
                service.undoChange(service.moveMail("own.m1", folder).undoToken());

                // Assert
                assertThat(changeOfMail(earlier).path("mailboxIds").toString()).isEqualTo("{\"f-junk\":true}");
                assertThat(changeOfMail(earlier).path("keywords/oba-blocked").isNull()).isTrue();
                assertThat(changeOfMail(earlier + 1).path("mailboxIds").toString()).isEqualTo("{\"f-trash\":true}");
                assertThat(changeOfMail(earlier + 1).path("keywords/oba-blocked").asBoolean()).isTrue();
            }
        }

        @Test
        @DisplayName("A mail whose marks the server does not tell goes to Blocked as well")
        void unknownMarks_countAsBlocked() {
            // Arrange: no marks at all in the answer.
            bench.stalwart.answerMethod("Email/get",
                    "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-trash\":true}}]}");

            // Act
            service.moveMail("own.m1", MailboxFolder.INBOX);

            // Assert
            assertThat(changeOfMail(0).path("mailboxIds").toString()).isEqualTo("{\"f-junk\":true}");
        }

        @Test
        @DisplayName("One that the user let through is an ordinary mail, in the bin too")
        void letThrough_isOrdinary() {
            // Arrange: the server marked it as spam itself, and the user moved it to the inbox.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", "\"$junk\":true"));

            // Act
            service.deleteMail("own.m1");

            // Assert: no mark.
            assertThat(changeOfMail(0).toString()).isEqualTo("{\"mailboxIds\":{\"f-trash\":true}}");
        }
    }

    @Nested
    @DisplayName("Marking a mail as read")
    class MarkRead {

        @Test
        @DisplayName("The undo makes an unread mail unread again")
        void unreadMail_becomesUnreadAgain() {
            // Arrange: an unread mail.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""));

            // Act: read it, then undo that.
            service.undoChange(service.markRead("own.m1").undoToken());

            // Assert: the mark is set, then taken away.
            assertThat(changeOfMail(0).toString()).isEqualTo("{\"keywords/$seen\":true}");
            assertThat(changeOfMail(1).toString()).isEqualTo("{\"keywords/$seen\":null}");
        }

        @Test
        @DisplayName("The undo leaves a mail read that was read before")
        void readMail_staysRead() {
            // Arrange: a mail that was read.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", "\"$seen\":true"));

            // Act: read it again, then undo that.
            service.undoChange(service.markRead("own.m1").undoToken());

            // Assert: still read.
            assertThat(changeOfMail(1).toString()).isEqualTo("{\"keywords/$seen\":true}");
        }
    }

    @Nested
    @DisplayName("Undoing a change")
    class UndoChange {

        @Test
        @DisplayName("A mail that was moved on since stays where it is")
        void movedOnMail_isNotTouched() {
            // Arrange: the mail was deleted, and is in the archive by the time of the undo.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""), mailIn("f-other", ""));
            String undoToken = service.deleteMail("own.m1").undoToken();

            // Act and Assert: too late, and only the delete reached the server.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(NotFoundException.class)
                    .hasMessageContaining("no longer be undone");
            assertThat(bench.stalwart.callsOf("Email/set")).hasSize(1);
        }

        @Test
        @DisplayName("A mail that is gone answers the same for every kind of change")
        void goneMail_cannotBeUndone() {
            // Arrange: the mail is marked as read, and then removed for good.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""), "{\"list\":[]}");
            String undoToken = service.markRead("own.m1").undoToken();

            // Act and Assert: too late, and only the mark reached the server. No text was ever fetched.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(NotFoundException.class)
                    .hasMessageContaining("no longer be undone");
            assertThat(bench.stalwart.callsOf("Email/set")).hasSize(1);
            assertThat(bench.stalwart.callsOf("Email/get")).noneMatch(call -> call.has("fetchTextBodyValues"));
        }

        @Test
        @DisplayName("A sent mail that was called back but not put back is brought back by a second undo")
        void undoThatGotStuck_isFinished() {
            // Arrange: the cancel works once, and the server fails when the mail is to go back to Drafts.
            String undoToken = bench.undoTokenHelper.write(new MailUndo("s1", null, List.of(new MailRestore("own.m1",
                    List.of("f-drafts"), "f-sent", Map.of("$draft", true)))));
            bench.stalwart.answerMethod("Email/get", mailIn("f-sent", ""));
            bench.stalwart.answerMethod("EmailSubmission/set", "{\"updated\":{\"s1\":null}}",
                    "{\"notUpdated\":{\"s1\":{\"type\":\"cannotUnsend\"}}}");
            bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"canceled\"}]}");
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"serverFail\"}}}",
                    "{\"updated\":{\"m1\":null}}");

            // Act: the first undo fails, and the user tries again.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(BadGatewayException.class);
            service.undoChange(undoToken);

            // Assert: the mail is a draft again.
            assertThat(changeOfMail(1).toString()).contains("{\"f-drafts\":true}").contains("$draft\":true");
        }

        @Test
        @DisplayName("An undo that put back one of its changes is finished by a second one")
        void undoneHalf_isFinished() {
            // Arrange: the mail is back in the inbox already, and still marked.
            String undoToken = bench.undoTokenHelper.write(new MailUndo(null, null, List.of(
                    new MailRestore("own.m1", List.of("f-inbox"), "f-trash", Map.of()),
                    new MailRestore("own.m1", List.of(), null, Map.of("$answered", false)))));
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""));

            // Act: undo it again.
            service.undoChange(undoToken);

            // Assert: the mark is taken away.
            assertThat(changeOfMail(1).toString()).isEqualTo("{\"keywords/$answered\":null}");
        }

        @Test
        @DisplayName("Another user's token opens nothing")
        void tokenOfAnotherUser_isRefused() {
            // Arrange: Ayla deletes a mail of info.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""));
            String undoToken = service.deleteMail("info.m1").undoToken();

            // Act: Berk, who is not in info, sends her token.
            bench.signIn(MailTestBench.BERK);

            // Assert: refused.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/set")).hasSize(1);
        }

        @Test
        @DisplayName("Text that is no token cannot be undone")
        void unreadableToken_isRefused() {
            // Act and Assert: no base64, no JSON, and JSON without a change.
            for (String undoToken : List.of("%%%", "abcd", "e30", "eyJyZXN0b3JlcyI6W3t9XX0")) {
                assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(NotFoundException.class);
            }
        }
    }
}
