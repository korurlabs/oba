package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.request.MailboxFileRequest;
import com.korur.oba.apps.mail.dto.request.MailboxReplyRequest;
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDraftResponse;
import com.korur.oba.apps.mail.dto.response.MailboxSentResponse;
import com.korur.oba.apps.mail.enums.MailSendOutcome;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.helper.MailTransferLimiter;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Writing and sending mail")
class MailboxWriteServiceImplUnitTest {

    private static final String CREATED = "{\"created\":{\"mail\":{\"id\":\"m9\"}}}";
    private static final String SENT = "{\"created\":{\"sending\":{\"id\":\"s1\"}}}";
    private static final String UPDATED = "{\"updated\":{\"m9\":null,\"m1\":null}}";

    private MailTestBench bench;
    private MailboxWriteServiceImpl service;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        service = bench.writeService;
        bench.stalwart.answerMethod("Email/set", CREATED, UPDATED);
        bench.stalwart.answerMethod("EmailSubmission/set", SENT);
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private static MailboxWriteRequest mailTo(MailboxKey from, String recipient, String draftId) {
        return new MailboxWriteRequest(UUID.randomUUID(), from, List.of(recipient), List.of(), "Offer", "Dear Berk",
                draftId, List.of());
    }

    private static String mailIn(String id, String folderId, String fields) {
        return "{\"list\":[{\"id\":\"" + id + "\",\"mailboxIds\":{\"" + folderId + "\":true}" + fields + "}]}";
    }

    private void refuseAddress(String address) {
        bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"final\","
                + "\"deliveryStatus\":{\"" + address + "\":{\"delivered\":\"no\","
                + "\"smtpReply\":\"550 5.1.1 Mailbox does not exist.\"}}}]}");
    }

    private void undoReply(String undoToken) {
        // The reply is in Sent and the mail in the inbox, for the check before the cancel and again after it
        bench.stalwart.answerMethod("EmailSubmission/set", "{\"updated\":{\"s1\":null}}");
        bench.stalwart.answerMethod("Email/get", mailIn("m9", "f-sent", ""), mailIn("m1", "f-inbox", ""),
                mailIn("m9", "f-sent", ""), mailIn("m1", "f-inbox", ""));
        bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m9\":null}}", "{\"updated\":{\"m1\":null}}");
        bench.changeService.undoChange(undoToken);
    }

    private static MailboxWriteRequest draftWithFile() {
        return new MailboxWriteRequest(null, MailboxKey.OWN, List.of(), List.of(), "Offer", "Dear Berk", null,
                List.of(new MailboxFileRequest("b1", "offer.pdf", "application/pdf")));
    }

    private static TooManyRequestsException noTurn() {
        return new TooManyRequestsException(ExceptionDomainMailError.API_TRANSFERS_BUSY,
                MailboxConstant.TRANSFER_RETRY_AFTER);
    }

    private void verifyNoErrorLogged() {
        verify(bench.loggingService, never()).error(any(), any(), anyString(), any(Object[].class));
        verify(bench.loggingService, never()).error(any(), any(), anyString(), any(Throwable.class),
                any(Object[].class));
    }

    private JsonNode createdMail() {
        return bench.stalwart.callsOf("Email/set").getFirst().path("create").path("mail");
    }

    @Nested
    @DisplayName("Saving a draft")
    class SaveDraft {

        @Test
        @DisplayName("An unfinished draft is saved as it is")
        void unfinishedDraft_isSaved() {
            // Act: no recipient yet.
            MailboxDraftResponse draft = service.saveDraft(mailTo(MailboxKey.OWN, "", null));

            // Assert: in Drafts, from the user's own address, and nothing sent.
            assertThat(draft.draftId()).isEqualTo("own.m9");
            assertThat(createdMail().path("mailboxIds").toString()).isEqualTo("{\"f-drafts\":true}");
            assertThat(createdMail().path("from").path(0).path("email").asString()).isEqualTo("ayla@example.test");
            assertThat(createdMail().path("keywords").path("$draft").asBoolean()).isTrue();
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        @Test
        @DisplayName("One with a file waits for its turn, and gives it back")
        void draftWithFile_givesItsTurnBack() {
            // Arrange: its turn.
            MailTransferLimiter.Turn turn = mock(MailTransferLimiter.Turn.class);
            doReturn(turn).when(bench.transferLimiter).enterMail(eq(MailTestBench.AYLA_ACCOUNT),
                    argThat(StalwartNewEmail::hasFiles));

            // Act: save it.
            service.saveDraft(draftWithFile());

            // Assert: the next one can go.
            verify(turn).close();
        }

        @Test
        @DisplayName("One with a file that the mail server refuses gives its turn back too")
        void failedDraftWithFile_givesItsTurnBack() {
            // Arrange: its turn, and a mail server that takes no mail.
            MailTransferLimiter.Turn turn = mock(MailTransferLimiter.Turn.class);
            doReturn(turn).when(bench.transferLimiter).enterMail(any(), any());
            bench.stalwart.refuseMethod("Email/set", "serverFail");

            // Act and Assert: it failed, and the next one can go.
            assertThatThrownBy(() -> service.saveDraft(draftWithFile())).isInstanceOf(BadGatewayException.class);
            verify(turn).close();
        }

        @Test
        @DisplayName("One with a file and no turn is refused before it reaches the mail server")
        void draftWithoutATurn_isRefused() {
            // Arrange: no turn came free in time.
            doThrow(noTurn()).when(bench.transferLimiter).enterMail(eq(MailTestBench.AYLA_ACCOUNT),
                    argThat(StalwartNewEmail::hasFiles));

            // Act and Assert: told to try again, and nothing is saved.
            assertThatThrownBy(() -> service.saveDraft(draftWithFile()))
                    .isExactlyInstanceOf(TooManyRequestsException.class);
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @Test
        @DisplayName("The draft it continues goes to the trash only after the new one is there")
        void earlierDraft_isReplaced() {
            // Arrange: a draft that was saved before.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-drafts", ""));

            // Act: save it again.
            service.saveDraft(mailTo(MailboxKey.OWN, "berk@example.test", "own.m1"));

            // Assert: first the new one, then the old one leaves.
            List<JsonNode> changes = bench.stalwart.callsOf("Email/set");
            assertThat(changes.get(0).has("create")).isTrue();
            assertThat(changes.get(1).path("update").path("m1").toString())
                    .isEqualTo("{\"mailboxIds\":{\"f-trash\":true}}");
        }

        @Test
        @DisplayName("The undo brings the earlier draft back and throws the new one away")
        void save_canBeUndone() {
            // Arrange: a draft that was saved before; after the save it is in the trash.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-drafts", ""), mailIn("m9", "f-drafts", ""),
                    mailIn("m1", "f-trash", ""));
            String undoToken = service.saveDraft(mailTo(MailboxKey.OWN, "", "own.m1")).undoToken();

            // Act: undo the save.
            bench.changeService.undoChange(undoToken);

            // Assert: the new one leaves, the old one is a draft again.
            List<JsonNode> changes = bench.stalwart.callsOf("Email/set");
            assertThat(changes.get(2).path("update").toString())
                    .isEqualTo("{\"m9\":{\"mailboxIds\":{\"f-trash\":true}}}");
            assertThat(changes.get(3).path("update").toString())
                    .isEqualTo("{\"m1\":{\"mailboxIds\":{\"f-drafts\":true}}}");
        }

        @Test
        @DisplayName("A mail that is no draft cannot be replaced")
        void receivedMail_isNotReplaced() {
            // Arrange: a mail in the inbox.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-inbox", ""));

            // Act and Assert: refused, and nothing changed.
            assertThatThrownBy(() -> service.saveDraft(mailTo(MailboxKey.OWN, "", "own.m1")))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Sending a mail")
    class SendMail {

        @Test
        @DisplayName("The server keeps it back, and the undo makes it a draft again")
        void send_canBeUndone() {
            // Arrange: the server lets the sending be canceled, and the mail is in Sent by then.
            bench.stalwart.answerMethod("EmailSubmission/set", SENT, "{\"updated\":{\"s1\":null}}");
            bench.stalwart.answerMethod("Email/get", mailIn("m9", "f-sent", ""));

            // Act: send, then undo.
            String undoToken = service.sendMail(mailTo(MailboxKey.OWN, "berk@example.test", null)).undoToken();
            bench.changeService.undoChange(undoToken);

            // Assert: held back, canceled, and in Drafts.
            JsonNode sending = bench.stalwart.callsOf("EmailSubmission/set").getFirst().path("create").path("sending");
            assertThat(sending.path("envelope").path("mailFrom").path("parameters").path("HOLDFOR").asString())
                    .isEqualTo(String.valueOf(MailboxConstant.SEND_HOLD_SECONDS));
            assertThat(bench.stalwart.callsOf("EmailSubmission/set").getLast().toString()).contains("canceled");
            JsonNode restored = bench.stalwart.callsOf("Email/set").getLast().path("update").path("m9");
            assertThat(restored.path("mailboxIds").toString()).isEqualTo("{\"f-drafts\":true}");
            assertThat(restored.path("keywords/$draft").asBoolean()).isTrue();
        }

        @Test
        @DisplayName("The draft it came from goes to the trash once it is sent")
        void sentMail_discardsItsDraft() {
            // Arrange: a draft that was saved before.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-drafts", ""));

            // Act: send it.
            service.sendMail(mailTo(MailboxKey.OWN, "berk@example.test", "own.m1"));

            // Assert: the last change moves the draft.
            assertThat(bench.stalwart.callsOf("Email/set").getLast().path("update").toString())
                    .isEqualTo("{\"m1\":{\"mailboxIds\":{\"f-trash\":true}}}");
        }

        @Test
        @DisplayName("A mail that has left cannot be undone, and stays in Sent")
        void leftMail_cannotBeUndone() {
            // Arrange: the server refuses the cancel.
            bench.stalwart.answerMethod("EmailSubmission/set", SENT,
                    "{\"notUpdated\":{\"s1\":{\"type\":\"cannotUnsend\"}}}");
            String undoToken = service.sendMail(mailTo(MailboxKey.OWN, "berk@example.test", null)).undoToken();

            // Act and Assert: said plainly, and the mail is not touched.
            assertThatThrownBy(() -> bench.changeService.undoChange(undoToken)).isInstanceOf(NotFoundException.class)
                    .hasMessageContaining("no longer be undone");
            assertThat(bench.stalwart.callsOf("Email/set")).hasSize(1);
        }

        @Test
        @DisplayName("A member of a shared mailbox sends from its address")
        void sharedAddress_isTheSender() {
            // Act: Ayla sends from info, which she is in.
            service.sendMail(mailTo(MailboxKey.INFO, "berk@example.test", null));

            // Assert: from info.
            assertThat(createdMail().path("from").path(0).path("email").asString()).isEqualTo("info@example.test");
        }

        @Test
        @DisplayName("Nobody sends from a shared address of a mailbox they are not in")
        void foreignSender_isRefused() {
            // Arrange: Berk is not in info.
            bench.signIn(MailTestBench.BERK);

            // Act and Assert: refused, and nothing is sent.
            assertThatThrownBy(() -> service.sendMail(mailTo(MailboxKey.INFO, "ayla@example.test", null)))
                    .isInstanceOf(ValidationException.class);
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        @Test
        @DisplayName("An address the mail server does not list for the user is refused")
        void unlistedSender_isRefused() {
            // Arrange: the server lets her send from nothing.
            bench.stalwart.answerMethod("Identity/get", "{\"list\":[]}");

            // Act and Assert: refused, and nothing is sent.
            assertThatThrownBy(() -> service.sendMail(mailTo(MailboxKey.INFO, "berk@example.test", null)))
                    .isInstanceOf(ValidationException.class);
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        @ParameterizedTest(name = "<{0}>")
        @ValueSource(strings = {"", "berk", "berk@", "a@example.test,b@example.test", "Berk <berk@example.test>",
                "berk@example.test\nBcc: eve@example.test"})
        @DisplayName("Only one real address is a recipient")
        void wrongRecipient_isRefused(String recipient) {
            // Act and Assert: no mail is made for it.
            assertThatThrownBy(() -> service.sendMail(mailTo(MailboxKey.OWN, recipient, null)))
                    .isInstanceOf(ValidationException.class);
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @Test
        @DisplayName("A mail the server refuses to send is not left behind")
        void refusedMail_isCleanedUp() {
            // Arrange: the mail is created, but not taken to be sent.
            bench.stalwart.answerMethod("EmailSubmission/set",
                    "{\"notCreated\":{\"sending\":{\"type\":\"forbiddenToSend\"}}}");

            // Act and Assert: refused, and the copy is in the trash.
            assertThatThrownBy(() -> service.sendMail(mailTo(MailboxKey.OWN, "berk@example.test", null)))
                    .isInstanceOf(ValidationException.class).hasMessageContaining("not sent");
            assertThat(bench.stalwart.callsOf("Email/set").getLast().path("update").path("m9").toString())
                    .isEqualTo("{\"mailboxIds\":{\"f-trash\":true}}");
        }

        @Test
        @DisplayName("A mail to an address that cannot get it is not sent, and its draft stays")
        void refusedAddress_keepsTheDraft() {
            // Arrange: it continues a draft, and the address has no mailbox.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-drafts", ""));
            refuseAddress("bark@example.test");

            // Act: send it.
            MailboxSentResponse answer = service.sendMail(mailTo(MailboxKey.OWN, "bark@example.test", "own.m1"));

            // Assert: nothing to undo, the address is named, and only the copy went to the trash.
            assertThat(answer).isEqualTo(new MailboxSentResponse(null, MailSendOutcome.RECIPIENT_REFUSED,
                    List.of("bark@example.test")));
            assertThat(bench.stalwart.callsOf("Email/set")).noneMatch(call -> call.path("update").has("m1"));
        }

        @Test
        @DisplayName("A second request with the same id answers for the mail that was sent, although its draft is gone")
        void sameSendId_isNotSentTwice() {
            // Arrange: a mail that continues a draft.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[]}", mailIn("m1", "f-drafts", ""));
            MailboxWriteRequest request = mailTo(MailboxKey.OWN, "berk@example.test", "own.m1");
            service.sendMail(request);

            // Arrange: the state comes first, then the mail in Sent, then the draft in the trash.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m9\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[]}",
                    mailIn("m9", "f-sent", ",\"messageId\":[\"" + request.sendId() + "@example.test\"]"),
                    mailIn("m1", "f-trash", ""));
            bench.stalwart.answerMethod("EmailSubmission/get",
                    "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"pending\"}]}");

            // Act: the user tries again.
            MailboxSentResponse again = service.sendMail(request);

            // Assert: one mail, with the id the client made, and the undo still works.
            assertThat(again.undoToken()).isNotEmpty();
            assertThat(createdMail().path("messageId").path(0).asString())
                    .isEqualTo(request.sendId() + "@example.test");
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).hasSize(1);
            // Assert: the draft is where it belongs, so nobody is told of a failure.
            verifyNoErrorLogged();
        }

        @Test
        @DisplayName("A mail that an earlier request sent too long ago has no undo")
        void mailSentLongAgo_hasNoUndo() {
            // Arrange: the mail is in Sent, and the server no longer knows its sending.
            MailboxWriteRequest request = mailTo(MailboxKey.OWN, "berk@example.test", null);
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m9\"]}");
            bench.stalwart.answerMethod("Email/get", mailIn("m9", "f-sent", ",\"messageId\":[\"" + request.sendId()
                    + "@example.test\"]"));
            bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[]}");

            // Act and Assert: nothing to call back.
            assertThat(service.sendMail(request).undoToken()).isNull();
        }

        @Test
        @DisplayName("A mail without an id of its own is refused")
        void missingSendId_isRefused() {
            // Act and Assert: refused before the server is asked.
            assertThatThrownBy(() -> service.sendMail(new MailboxWriteRequest(null, MailboxKey.OWN,
                    List.of("berk@example.test"), List.of(), "Offer", "Dear Berk", null, List.of())))
                    .isInstanceOf(ValidationException.class);
            assertThat(bench.stalwart.requests()).isEmpty();
        }

        @Test
        @DisplayName("A draft that went just before does not make a sent mail look unsent")
        void draftThatWent_isStillSent() {
            // Arrange: the draft it came from is gone by the time it is to be removed.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-drafts", ""));
            bench.stalwart.answerMethod("Email/set", CREATED, "{\"notUpdated\":{\"m1\":{\"type\":\"notFound\"}}}");

            // Act and Assert: the answer is that of a sent mail, and nothing failed.
            assertThat(service.sendMail(mailTo(MailboxKey.OWN, "berk@example.test", "own.m1")).undoToken())
                    .isNotEmpty();
            verifyNoErrorLogged();
        }

        @Test
        @DisplayName("A draft that cannot be removed does not make a sent mail look unsent, and is logged")
        void draftLeftBehind_isStillSent() {
            // Arrange: the mail server does not move the draft.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-drafts", ""));
            bench.stalwart.answerMethod("Email/set", CREATED, "{\"notUpdated\":{\"m1\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: the answer is that of a sent mail.
            assertThat(service.sendMail(mailTo(MailboxKey.OWN, "berk@example.test", "own.m1")).undoToken())
                    .isNotEmpty();
            verify(bench.loggingService).error(any(), any(), eq(MailboxExceptionLogConstant.FOLLOW_UP_FAILED),
                    any(Object[].class));
        }
    }

    @Nested
    @DisplayName("Replying to a mail")
    class ReplyToMail {

        @Test
        @DisplayName("It goes from the shared address to the sender, in the same conversation")
        void reply_staysInTheConversation() {
            // Arrange: a mail to info with an answer address of its own.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-inbox", ",\"subject\":\"Question\","
                    + "\"messageId\":[\"id-2\"],\"references\":[\"id-1\"],"
                    + "\"from\":[{\"email\":\"no-reply@shop.test\"}],\"replyTo\":[{\"email\":\"help@shop.test\"}]"));

            // Act: reply with a file.
            service.replyToMail("info.m1", new MailboxReplyRequest(UUID.randomUUID(), "Here it is.",
                    List.of(new MailboxFileRequest("b1", "../offer.pdf", "application/pdf")), false));

            // Assert: the headers other programs need, and the mail marked as answered.
            JsonNode reply = createdMail();
            assertThat(reply.path("from").path(0).path("email").asString()).isEqualTo("info@example.test");
            assertThat(reply.path("to").path(0).path("email").asString()).isEqualTo("help@shop.test");
            assertThat(reply.path("subject").asString()).isEqualTo("Re: Question");
            assertThat(reply.path("inReplyTo").toString()).isEqualTo("[\"id-2\"]");
            assertThat(reply.path("references").toString()).isEqualTo("[\"id-1\",\"id-2\"]");
            assertThat(reply.path("attachments").path(0).path("name").asString()).doesNotContain("/");
            JsonNode mark = bench.stalwart.callsOf("Email/set").getLast();
            assertThat(mark.path("accountId").asString()).isEqualTo(MailTestBench.INFO_ACCOUNT);
            assertThat(mark.path("update").path("m1").toString()).isEqualTo("{\"keywords/$answered\":true}");
        }

        @Test
        @DisplayName("A reply to a mail the user sent goes to its recipient again")
        void ownMail_isFollowedUp() {
            // Arrange: a mail in Sent.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-sent", ",\"from\":[{\"email\":"
                    + "\"ayla@example.test\"}],\"to\":[{\"email\":\"can@shop.test\"}]"));

            // Act: write after it.
            service.replyToMail("own.m1", new MailboxReplyRequest(UUID.randomUUID(), "One more thing", List.of(), false));

            // Assert: not to herself.
            assertThat(createdMail().path("to").path(0).path("email").asString()).isEqualTo("can@shop.test");
        }

        @Test
        @DisplayName("A reply to a sent mail that was archived goes to its recipient again too")
        void archivedOwnMail_isFollowedUp() {
            // Arrange: a mail she sent, in the archive by now.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-archive", ",\"from\":[{\"email\":"
                    + "\"ayla@example.test\"}],\"to\":[{\"email\":\"can@shop.test\"}]"));

            // Act: write after it.
            service.replyToMail("own.m1", new MailboxReplyRequest(UUID.randomUUID(), "One more thing", List.of(), false));

            // Assert: not to herself.
            assertThat(createdMail().path("to").path(0).path("email").asString()).isEqualTo("can@shop.test");
        }

        @ParameterizedTest(name = "in {0}")
        @ValueSource(strings = {"f-sent", "f-archive"})
        @DisplayName("A mail the user sent from info is followed up from info, never from their personal address")
        void mailSentFromInfo_isFollowedUpFromInfo(String folderId) {
            // Arrange: its copy is in Ayla's own mailbox.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", folderId, ",\"from\":[{\"email\":"
                    + "\"info@example.test\"}],\"to\":[{\"email\":\"can@shop.test\"}]"));

            // Act: write after it.
            service.replyToMail("own.m1", new MailboxReplyRequest(UUID.randomUUID(), "One more thing", List.of(), false));

            // Assert: the customer sees one sender.
            assertThat(createdMail().path("from").path(0).path("email").asString()).isEqualTo("info@example.test");
        }

        @ParameterizedTest(name = "in {0}")
        @ValueSource(strings = {"f-sent", "f-archive", "f-trash"})
        @DisplayName("A mail the user sent from a mailbox they left is not followed up from their personal address")
        void mailSentFromLeftMailbox_isRefused(String folderId) {
            // Arrange: Ayla is not in sales any more, and the mail was never blocked.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", folderId, ",\"keywords\":{},\"from\":[{\"email\":"
                    + "\"sales@example.test\"}],\"to\":[{\"email\":\"can@shop.test\"}]"));

            // Act and Assert: refused, and nothing is sent.
            assertThatThrownBy(() -> service.replyToMail("own.m1", new MailboxReplyRequest(UUID.randomUUID(),
                    "One more thing", List.of(), false))).isExactlyInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_SENDER_NOT_ALLOWED.getMessage());
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @Test
        @DisplayName("A mail a colleague sent from a shared mailbox is answered there, also from the archive")
        void archivedMailFromSharedMailbox_isAnswered() {
            // Arrange: sales wrote to Ayla, who is not in sales.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-archive", ",\"from\":[{\"email\":"
                    + "\"sales@example.test\"}],\"to\":[{\"email\":\"ayla@example.test\"}]"));

            // Act: answer it.
            service.replyToMail("own.m1", new MailboxReplyRequest(UUID.randomUUID(), "Thanks", List.of(), false));

            // Assert: from Ayla to sales.
            assertThat(createdMail().path("from").path(0).path("email").asString()).isEqualTo("ayla@example.test");
            assertThat(createdMail().path("to").path(0).path("email").asString()).isEqualTo("sales@example.test");
        }

        @Test
        @DisplayName("A mail that was deleted during the reply does not make the reply look unsent")
        void mailDeletedMeanwhile_isStillAnswered() {
            // Arrange: the mail is gone by the time it is to be marked.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-inbox",
                    ",\"from\":[{\"email\":\"can@shop.test\"}]"));
            bench.stalwart.answerMethod("Email/set", CREATED, "{\"notUpdated\":{\"m1\":{\"type\":\"notFound\"}}}");

            // Act and Assert: sent, and nothing failed.
            assertThat(service.replyToMail("own.m1", new MailboxReplyRequest(UUID.randomUUID(), "Thanks", List.of(), false))
                    .undoToken()).isNotEmpty();
            verifyNoErrorLogged();
        }

        @Test
        @DisplayName("The undo cancels the reply, throws it away and leaves the mail unanswered")
        void reply_canBeUndone() {
            // Arrange: a reply that was sent.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-inbox",
                    ",\"from\":[{\"email\":\"can@shop.test\"}]"));
            String undoToken = service.replyToMail("own.m1", new MailboxReplyRequest(UUID.randomUUID(), "Thanks",
                    List.of(), false)).undoToken();

            // Act: undo it.
            undoReply(undoToken);

            // Assert: canceled, in the trash and not in Drafts, and the mark is gone.
            assertThat(bench.stalwart.callsOf("EmailSubmission/set").getLast().toString()).contains("canceled");
            List<JsonNode> changes = bench.stalwart.callsOf("Email/set");
            assertThat(changes.get(changes.size() - 2).path("update").toString())
                    .isEqualTo("{\"m9\":{\"mailboxIds\":{\"f-trash\":true}}}");
            assertThat(changes.getLast().path("update").toString())
                    .isEqualTo("{\"m1\":{\"keywords/$answered\":null}}");
        }

        @Test
        @DisplayName("The undo of a reply that was requested twice leaves the mail unanswered too")
        void repeatedReply_canBeUndone() {
            // Arrange: the first request sent the reply and marked the mail, and its answer was lost.
            MailboxReplyRequest request = new MailboxReplyRequest(UUID.randomUUID(), "Thanks", List.of(), false);
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m9\"]}");
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-inbox",
                            ",\"from\":[{\"email\":\"can@shop.test\"}],\"keywords\":{\"$answered\":true}"),
                    "{\"list\":[]}", mailIn("m9", "f-sent", ",\"messageId\":[\"" + request.sendId()
                            + "@example.test\"]"));
            bench.stalwart.answerMethod("EmailSubmission/get",
                    "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"pending\"}]}");
            bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m1\":null}}");
            String undoToken = service.replyToMail("own.m1", request).undoToken();

            // Act: undo what the second request answered.
            undoReply(undoToken);

            // Assert: nothing was sent a second time, and the mark is gone.
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).noneMatch(call -> call.has("create"));
            assertThat(bench.stalwart.callsOf("Email/set").getLast().path("update").toString())
                    .isEqualTo("{\"m1\":{\"keywords/$answered\":null}}");
        }

        @Test
        @DisplayName("A mail in a mailbox the user is not in cannot be answered")
        void foreignMail_isNotAnswered() {
            // Arrange: Berk is not in info.
            bench.signIn(MailTestBench.BERK);

            // Act and Assert: not found, and nothing is sent.
            assertThatThrownBy(() -> service.replyToMail("info.m1", new MailboxReplyRequest(UUID.randomUUID(), "Hi",
                    List.of(), false))).isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        @Test
        @DisplayName("A mail whose reply reached nobody does not count as answered")
        void refusedReply_leavesTheMailUnanswered() {
            // Arrange: the sender's address has no mailbox.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-inbox",
                    ",\"from\":[{\"email\":\"bark@example.test\"}]"));
            refuseAddress("bark@example.test");

            // Act: reply to it.
            MailboxSentResponse answer = service.replyToMail("own.m1",
                    new MailboxReplyRequest(UUID.randomUUID(), "Thanks", List.of(), false));

            // Assert: not sent, and the mail is as it was.
            assertThat(answer.outcome()).isEqualTo(MailSendOutcome.RECIPIENT_REFUSED);
            assertThat(bench.stalwart.callsOf("Email/set")).noneMatch(call -> call.path("update").has("m1"));
        }

        @Test
        @DisplayName("A mail that cannot be marked as answered does not make a sent reply look unsent, and is logged")
        void unmarkedMail_isStillAnswered() {
            // Arrange: the mail server does not mark the mail.
            bench.stalwart.answerMethod("Email/get", mailIn("m1", "f-inbox",
                    ",\"from\":[{\"email\":\"can@shop.test\"}]"));
            bench.stalwart.answerMethod("Email/set", CREATED, "{\"notUpdated\":{\"m1\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: the answer is that of a sent reply.
            assertThat(service.replyToMail("own.m1", new MailboxReplyRequest(UUID.randomUUID(), "Thanks", List.of(), false))
                    .undoToken()).isNotEmpty();
            verify(bench.loggingService).error(any(), any(), eq(MailboxExceptionLogConstant.FOLLOW_UP_FAILED),
                    any(Object[].class));
        }
    }

    @Nested
    @DisplayName("Uploading a file")
    class UploadFile {

        @Test
        @DisplayName("The answer is what a mail names the file by")
        void file_isUploaded() {
            // Act: upload a file whose type is no type.
            MailboxAttachmentResponse file = service.uploadFile(new MockMultipartFile("file", "a/offer.pdf",
                    "not a type", new byte[]{1, 2, 3}));

            // Assert: a safe type and name.
            assertThat(file.id()).isEqualTo("blob-new");
            assertThat(file.contentType()).isEqualTo("application/octet-stream");
            assertThat(file.name()).doesNotContain("/");
            assertThat(bench.stalwart.requests().getLast().body()).containsExactly(1, 2, 3);
        }

        @Test
        @DisplayName("A file over the limit is refused before the mail server is asked")
        void oversizedFile_isRefused() {
            // Arrange: one byte too many.
            MultipartFile file = mock(MultipartFile.class);
            when(file.getSize()).thenReturn(MailboxConstant.FILE_MAX_BYTES + 1);

            // Act and Assert: nothing goes out.
            assertThatThrownBy(() -> service.uploadFile(file)).isExactlyInstanceOf(ApplicationException.class);
            assertThat(bench.stalwart.requests()).isEmpty();
        }

        @Test
        @DisplayName("A file above the limit of all people together is refused before it reaches the mail server")
        void fileWithoutATurn_isRefused() {
            // Arrange: no turn came free in time.
            doThrow(noTurn()).when(bench.transferLimiter).enterUpload(MailTestBench.AYLA_ACCOUNT);
            MockMultipartFile file = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1});

            // Act and Assert: told to try again, and the mail server never sees the file.
            assertThatThrownBy(() -> service.uploadFile(file)).isExactlyInstanceOf(TooManyRequestsException.class);
            assertThat(bench.stalwart.requests()).noneMatch(request -> request.path().contains("/jmap/upload"));
        }

        @Test
        @DisplayName("Uploads that arrived give their turn back")
        void finishedUploads_leaveRoom() {
            // Arrange: as many as there are turns, one after the other.
            MockMultipartFile file = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1});
            for (int upload = 0; upload < MailboxConstant.UPLOADS_MAX; upload++) {
                service.uploadFile(file);
            }

            // Act and Assert: there is a turn at once.
            assertThat(service.uploadFile(file).id()).isEqualTo("blob-new");
        }

        @Test
        @DisplayName("Uploads that fail give their turn back")
        void failedUploads_leaveRoom() {
            // Arrange: more failures than there are turns.
            MockMultipartFile file = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1});
            bench.stalwart.failWith(500);
            for (int failure = 0; failure < MailboxConstant.UPLOADS_MAX + 1; failure++) {
                assertThatThrownBy(() -> service.uploadFile(file)).isInstanceOf(BadGatewayException.class);
            }

            // Act: the mail server is back.
            bench.stalwart.failWith(0);

            // Assert: there is a turn at once.
            assertThat(service.uploadFile(file).id()).isEqualTo("blob-new");
        }
    }
}
