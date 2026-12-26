package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.MailUndo;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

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

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = MailboxFolder.class, names = {"DRAFTS", "SENT", "TRASH"})
        @DisplayName("Nothing is moved into Drafts, Sent or the bin")
        void foldersWithAMeaning_areRefused(MailboxFolder folder) {
            // Act and Assert: refused before the server is asked.
            assertThatThrownBy(() -> service.moveMail("own.m1", folder)).isInstanceOf(ValidationException.class);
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

        @Test
        @DisplayName("A deleted mail can be moved out of the bin")
        void deletedMail_comesBack() {
            // Arrange: a mail that was deleted before.
            bench.stalwart.answerMethod("Email/get", mailIn("f-trash", ""));

            // Act: move it to the inbox.
            service.moveMail("own.m1", MailboxFolder.INBOX);

            // Assert: it is there, and nowhere else.
            assertThat(changeOfMail(0).toString()).isEqualTo("{\"mailboxIds\":{\"f-inbox\":true}}");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = MailboxFolder.class, names = {"INBOX", "LATER", "ARCHIVE", "BLOCKED"})
        @DisplayName("A blocked mail in the bin goes back to Blocked, whichever folder was asked for")
        void blockedMail_goesBackToBlocked(MailboxFolder folder) {
            // Arrange: it was deleted in Blocked.
            bench.stalwart.answerMethod("Email/get", mailIn("f-trash", "\"oba-blocked\":true"));

            // Act: move it.
            service.moveMail("own.m1", folder);

            // Assert: only there the user can let it through.
            assertThat(changeOfMail(0).path("mailboxIds").toString()).isEqualTo("{\"f-junk\":true}");
        }

        @Test
        @DisplayName("A mail in the bin whose marks the server does not tell goes to Blocked as well")
        void unknownMarks_countAsBlocked() {
            // Arrange: no marks at all in the answer.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-trash\":true}}]}");

            // Act: move it to the inbox.
            service.moveMail("own.m1", MailboxFolder.INBOX);

            // Assert: the safe place.
            assertThat(changeOfMail(0).path("mailboxIds").toString()).isEqualTo("{\"f-junk\":true}");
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
        @DisplayName("A mail in the bin is not deleted again, because that would destroy it")
        void mailInTheBin_isRefused() {
            // Arrange: a mail that was deleted before.
            bench.stalwart.answerMethod("Email/get", mailIn("f-trash", ""));

            // Act and Assert: refused, and nothing changed.
            assertThatThrownBy(() -> service.deleteMail("own.m1")).isInstanceOf(ValidationException.class);
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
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
    @DisplayName("Answering an invitation")
    class AnswerInvitation {

        @BeforeEach
        void setUp() {
            bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL);
            bench.stalwart.answerMethod("CalendarEvent/parse",
                    MailTestBench.parsed(MailTestBench.event("e1", "2026-12-28", "needs-action", "")));
            bench.stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e1\"]}");
            bench.stalwart.answerMethod("CalendarEvent/get",
                    MailTestBench.listed(MailTestBench.event("e1", "2026-12-28", "needs-action", "")));
            bench.stalwart.answerMethod("CalendarEvent/set", "{\"updated\":{\"e1\":null}}");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"ACCEPTED,oba-accepted,oba-declined", "DECLINED,oba-declined,oba-accepted"})
        @DisplayName("The mail gets the mark of the answer and loses the other one")
        void answer_marksTheMail(MailboxInvitationAnswer answer, String given, String other) {
            // Act: answer it.
            service.answerInvitation("own.m1", answer);

            // Assert: a mark that is null is taken away.
            assertThat(changeOfMail(0).path("keywords/" + given).asBoolean()).isTrue();
            assertThat(changeOfMail(0).path("keywords/" + other).isNull()).isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(MailboxInvitationAnswer.class)
        @DisplayName("When the mail was deleted meanwhile the answer still counts and can be taken back")
        void mailDeletedMeanwhile_isStillAnswered(MailboxInvitationAnswer answer) {
            // Arrange: somebody removes the mail while the calendar takes the answer.
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"notFound\"}}}");

            // Act: answer it, then take that back.
            service.undoChange(service.answerInvitation("own.m1", answer).undoToken());

            // Assert: the organizer hears both, and nothing failed.
            assertThat(answersGiven()).containsExactly(answer.getValue(), "needs-action");
            verify(bench.loggingService, never()).error(any(), any(), anyString(), any(Object[].class));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(MailboxInvitationAnswer.class)
        @DisplayName("When the server does not mark the mail the answer still counts and can be taken back")
        void unmarkedMail_isStillAnswered(MailboxInvitationAnswer answer) {
            // Arrange: the calendar takes the answer, and the mail does not take the mark.
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"serverFail\"}}}");

            // Act: answer it, then take that back.
            service.undoChange(service.answerInvitation("own.m1", answer).undoToken());

            // Assert: the organizer hears both, and the failure is in the log.
            assertThat(answersGiven()).containsExactly(answer.getValue(), "needs-action");
            verify(bench.loggingService).error(any(), eq(LogLayer.SERVICE),
                    eq(MailboxExceptionLogConstant.ANSWERED_MAIL_NOT_MARKED), any(Object[].class));
        }

        @Test
        @DisplayName("A mail that goes just after its answer was taken back does not make the undo too late")
        void mailGoneDuringUndo_isStillUndone() {
            // Arrange: an accepted invitation, whose mail is there at the check and gone when its mark is to go.
            String undoToken = service.answerInvitation("own.m1", MailboxInvitationAnswer.ACCEPTED).undoToken();
            bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL,
                    "{\"list\":[],\"notFound\":[\"m1\"]}");

            // Act: take it back.
            service.undoChange(undoToken);

            // Assert: the organizer has the earlier answer.
            assertThat(answersGiven()).containsExactly("accepted", "needs-action");
        }

        @Test
        @DisplayName("An undo that took the answer back and left the mark is finished by a second one")
        void undoThatGotStuck_isFinished() {
            // Arrange: an accepted invitation, whose mark the server does not take away the first time.
            String undoToken = service.answerInvitation("own.m1", MailboxInvitationAnswer.ACCEPTED).undoToken();
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"serverFail\"}}}", UPDATED);

            // Act: the first undo fails, and the user tries again.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(BadGatewayException.class);
            service.undoChange(undoToken);

            // Assert: the mark is gone, and the organizer has the earlier answer.
            assertThat(changeOfMail(2).path("keywords/oba-accepted").isNull()).isTrue();
            assertThat(answersGiven().getLast()).isEqualTo("needs-action");
        }

        private List<String> answersGiven() {
            List<String> answers = new ArrayList<>();
            // Each change of the event holds one answer
            for (JsonNode call : bench.stalwart.callsOf("CalendarEvent/set")) {
                for (JsonNode answer : call.path("update").path("e1")) {
                    answers.add(answer.asString());
                }
            }
            return answers;
        }

        @Test
        @DisplayName("The undo gives the earlier answer again")
        void undo_restoresTheAnswer() {
            // Arrange: an accepted invitation.
            String undoToken = service.answerInvitation("own.m1", MailboxInvitationAnswer.ACCEPTED).undoToken();

            // Act: take it back.
            service.undoChange(undoToken);

            // Assert: the organizer hears that there is no answer yet.
            assertThat(bench.stalwart.callsOf("CalendarEvent/set").getLast().path("update").path("e1").toString())
                    .contains("needs-action");
        }

        @Test
        @DisplayName("When the mail is gone the undo is refused, and the organizer hears nothing")
        void undoOfGoneMail_keepsTheAnswer() {
            // Arrange: an accepted invitation, whose mail is then removed for good.
            String undoToken = service.answerInvitation("own.m1", MailboxInvitationAnswer.ACCEPTED).undoToken();
            bench.stalwart.answerMethod("Email/get", "{\"list\":[],\"notFound\":[\"m1\"]}");

            // Act and Assert: too late, and only the acceptance reached the calendar.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
            assertThat(bench.stalwart.callsOf("CalendarEvent/set")).hasSize(1);
        }

        @Test
        @DisplayName("A mail without an invitation has nothing to answer")
        void otherMail_isRefused() {
            // Arrange: a mail with text only.
            bench.stalwart.answerMethod("Email/get", mailIn("f-inbox", ""));

            // Act and Assert: neither the calendar nor the mail changes.
            assertThatThrownBy(() -> service.answerInvitation("own.m1", MailboxInvitationAnswer.ACCEPTED))
                    .isInstanceOf(NotFoundException.class).hasMessageContaining("no invitation");
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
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
            String undoToken = undoOfSending();
            bench.stalwart.answerMethod("Email/get", mailIn("f-sent", ""));
            bench.stalwart.answerMethod("EmailSubmission/set", "{\"updated\":{\"s1\":null}}",
                    "{\"notUpdated\":{\"s1\":{\"type\":\"cannotUnsend\"}}}");
            bench.stalwart.answerMethod("EmailSubmission/get",
                    "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"canceled\"}]}");
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"serverFail\"}}}",
                    "{\"updated\":{\"m1\":null}}");

            // Act: the first undo fails, and the user tries again.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(BadGatewayException.class);
            service.undoChange(undoToken);

            // Assert: the mail is a draft again.
            assertThat(changeOfMail(1).toString()).contains("{\"f-drafts\":true}").contains("$draft\":true");
        }

        private String undoOfSending() {
            return bench.undoTokenHelper.write(new MailUndo("s1", null, List.of(new MailRestore("own.m1",
                    List.of("f-drafts"), "f-sent", Map.of("$draft", true)))));
        }

        @Test
        @DisplayName("A sent mail that has left stays in Sent")
        void leftMail_isNotPutBack() {
            // Arrange: the server does not cancel it, because it is on its way.
            String undoToken = undoOfSending();
            bench.stalwart.answerMethod("Email/get", mailIn("f-sent", ""));
            bench.stalwart.answerMethod("EmailSubmission/set",
                    "{\"notUpdated\":{\"s1\":{\"type\":\"cannotUnsend\"}}}");
            bench.stalwart.answerMethod("EmailSubmission/get",
                    "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"final\"}]}");

            // Act and Assert: too late, and the mail does not look like a draft again.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "moved on | {\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-other\":true}}]}",
                "destroyed | {\"list\":[],\"notFound\":[\"m1\"]}"})
        @DisplayName("A sent mail that cannot be put back is not called back either")
        void sentMailElsewhere_isNotCalledBack(String what, String answer) {
            // Arrange: it is not in Sent any more, and the server still holds it.
            String undoToken = undoOfSending();
            bench.stalwart.answerMethod("Email/get", answer);

            // Act and Assert: refused, and the mail goes out as the user was told.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        @Test
        @DisplayName("When a mail is moved just after it was called back, the user learns that it was not sent")
        void mailMovedAfterCancel_isNotSent() {
            // Arrange: in Sent at the check, and elsewhere once its sending is canceled.
            String undoToken = undoOfSending();
            bench.stalwart.answerMethod("Email/get", mailIn("f-sent", ""), mailIn("f-other", ""));
            bench.stalwart.answerMethod("EmailSubmission/set", "{\"updated\":{\"s1\":null}}");

            // Act and Assert: not the answer for a mail that went out.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(ConflictException.class)
                    .hasMessage(ExceptionDomainMailError.STA_MAIL_NOT_RESTORED.getMessage());
        }

        private String undoOfTwoMails(String submissionId) {
            return bench.undoTokenHelper.write(new MailUndo(submissionId, null, List.of(
                    new MailRestore("own.m1", List.of("f-inbox"), "f-trash", Map.of()),
                    new MailRestore("own.m2", List.of("f-inbox"), "f-trash", Map.of()))));
        }

        private String otherMailIn(String folderId) {
            return "{\"list\":[{\"id\":\"m2\",\"mailboxIds\":{\"" + folderId + "\":true}}]}";
        }

        @Test
        @DisplayName("A mail that was moved on does not keep the next one from going back")
        void nextMail_stillGoesBack() {
            // Arrange: two mails were deleted, and the first is in another folder by now.
            String undoToken = undoOfTwoMails(null);
            bench.stalwart.answerMethod("Email/get", mailIn("f-other", ""), otherMailIn("f-trash"));
            bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m2\":null}}");

            // Act: undo it, which is too late for the first.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());

            // Assert: the second is back, and the first was not touched.
            assertThat(bench.stalwart.callsOf("Email/set")).singleElement().satisfies(change ->
                    assertThat(change.path("update").toString())
                            .isEqualTo("{\"m2\":{\"mailboxIds\":{\"f-inbox\":true}}}"));
        }

        @Test
        @DisplayName("After the cancel the next one goes back too, and the user learns that nothing was sent")
        void nextMailAfterCancel_stillGoesBack() {
            // Arrange: both are there at the check, and the first is moved right after the cancel.
            String undoToken = undoOfTwoMails("s1");
            bench.stalwart.answerMethod("Email/get", mailIn("f-trash", ""), otherMailIn("f-trash"),
                    mailIn("f-other", ""), otherMailIn("f-trash"));
            bench.stalwart.answerMethod("EmailSubmission/set", "{\"updated\":{\"s1\":null}}");
            bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m2\":null}}");

            // Act: undo it.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(ConflictException.class)
                    .hasMessage(ExceptionDomainMailError.STA_MAIL_NOT_RESTORED.getMessage());

            // Assert: the second is back.
            assertThat(bench.stalwart.callsOf("Email/set")).singleElement().satisfies(change ->
                    assertThat(change.path("update").has("m2")).isTrue());
        }

        @Test
        @DisplayName("A failure of the server ends the undo at once")
        void serverFailure_endsTheUndo() {
            // Arrange: the server fails when the first mail is to go back.
            String undoToken = undoOfTwoMails(null);
            bench.stalwart.answerMethod("Email/get", mailIn("f-trash", ""), otherMailIn("f-trash"));
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m1\":{\"type\":\"serverFail\"}}}");

            // Act and Assert: the failure itself is the answer, and the second mail waits for the next try.
            assertThatThrownBy(() -> service.undoChange(undoToken)).isInstanceOf(BadGatewayException.class);
            assertThat(bench.stalwart.callsOf("Email/set")).hasSize(1);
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
            // Act and Assert: refused before the server is asked.
            assertThatThrownBy(() -> service.undoChange("%%%")).isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.requests()).isEmpty();
        }
    }
}
