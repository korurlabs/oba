package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailFile;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxContactResponse;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.support.StalwartServerStub.StoredBlob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Reading the user's mail")
class MailboxQueryServiceImplUnitTest {

    private MailTestBench bench;
    private MailboxQueryServiceImpl service;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        service = bench.queryService;
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private void answerMail(String fields) {
        bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\"," + fields + "}]}");
    }

    @Nested
    @DisplayName("Reading one mail")
    class GetMail {

        @Test
        @DisplayName("Its HTML is filtered, its files are named, and it stays unread")
        void mail_isReadSafely() {
            // Arrange: a mail with a script, a tracking picture and a file with a path in its name.
            answerMail("""
                    "mailboxIds":{"f-inbox":true},"from":[{"email":"selin@out.test"}],
                    "header:List-Id:asText":"<news.out.test>",
                    "textBody":[{"partId":"1","size":40,"type":"text/plain"}],
                    "htmlBody":[{"partId":"2","size":40,"type":"text/html"}],
                    "bodyValues":{"1":{"value":"Hi"},
                      "2":{"value":"<p>Hi<script>x()</script><img src='https://t.test/a'></p>"}},
                    "attachments":[{"blobId":"b1","name":"../offer.pdf","size":12,"type":"application/pdf"}]""");

            // Act: read it.
            MailboxMessageResponse mail = service.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert: what is inside, and that nothing on the server changed.
            assertThat(mail.row().id()).isEqualTo("own.m1");
            assertThat(mail.row().folder()).isEqualTo(MailboxFolder.INBOX);
            assertThat(mail.row().isUnread()).isTrue();
            assertThat(mail.text()).isEqualTo("Hi");
            assertThat(mail.html()).isEqualTo("<p>Hi<img></p>\n");
            assertThat(mail.hasBlockedImages()).isTrue();
            assertThat(mail.isAutomatic()).isTrue();
            assertThat(mail.attachments()).containsExactly(new MailboxAttachmentResponse("b1", "offer.pdf",
                    "application/pdf", 12));
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @Test
        @DisplayName("A photo between two paragraphs is one of the files, once, and can be opened")
        void photoInTheText_isAFile() throws IOException {
            // Arrange: as Apple Mail sends it, in both bodies and not among the attachments.
            String body = "[{\"partId\":\"1\",\"blobId\":\"t1\",\"size\":2,\"type\":\"text/plain\"},"
                    + "{\"partId\":\"2\",\"blobId\":\"b1\",\"size\":3000000,\"name\":\"photo.jpg\","
                    + "\"type\":\"image/jpeg\"}]";
            answerMail("\"mailboxIds\":{\"f-inbox\":true},\"textBody\":" + body + ",\"htmlBody\":" + body
                    + ",\"attachments\":[],\"bodyValues\":{\"1\":{\"value\":\"Hi\"}}");
            bench.stalwart.storeBlob(MailTestBench.AYLA_ACCOUNT, "b1", new StoredBlob("image/jpeg", new byte[]{7}));

            // Act: read the mail, and open the photo.
            MailboxMessageResponse mail = service.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert: listed once, its size does not keep the text away, and its bytes arrive.
            assertThat(mail.attachments()).containsExactly(new MailboxAttachmentResponse("b1", "photo.jpg",
                    "image/jpeg", 3000000));
            assertThat(mail.text()).isEqualTo("Hi");
            assertThat(mail.isCut()).isFalse();
            try (InputStream content = service.openAttachment("own.m1", "b1").content()) {
                assertThat(content.readAllBytes()).containsExactly(7);
            }
        }

        @Test
        @DisplayName("The text of a mail of many large parts is not fetched, only its beginning is shown")
        void manyLargeParts_areNotFetched() {
            // Arrange: 65 parts of half a megabyte.
            List<String> parts = new ArrayList<>();
            for (int number = 0; number < 65; number++) {
                parts.add("{\"partId\":\"" + number + "\",\"blobId\":\"t" + number
                        + "\",\"size\":524288,\"type\":\"text/plain\"}");
            }
            answerMail("\"mailboxIds\":{\"f-inbox\":true},\"preview\":\"Hello\",\"textBody\":" + parts);

            // Act: read it.
            MailboxMessageResponse mail = service.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert: the server was never asked for the text.
            assertThat(mail.text()).isEqualTo("Hello");
            assertThat(mail.isCut()).isTrue();
            assertThat(bench.stalwart.callsOf("Email/get")).noneMatch(call -> call.has("fetchTextBodyValues"));
        }

        @Test
        @DisplayName("A mail of a mailbox the user is not in is not found, and the server is not asked for it")
        void foreignMailbox_isNotFound() {
            // Arrange: Berk is not in info.
            bench.signIn(MailTestBench.BERK);

            // Act and Assert: the same answer as for a mail that does not exist.
            assertThatThrownBy(() -> service.getMail("info.m1", false, ZoneOffset.UTC)).isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/get")).isEmpty();
        }

        @Test
        @DisplayName("An id that is no id never reaches the mail server")
        void malformedIds_areNotFound() {
            // Act and Assert: each is refused before a request.
            for (String id : List.of("", "m1", "own.", "own.a/b", "own.a b", "acc-foreign.m1", "own.\u0000")) {
                assertThatThrownBy(() -> service.getMail(id, false, ZoneOffset.UTC)).isInstanceOf(NotFoundException.class);
            }
            assertThat(bench.stalwart.callsOf("Email/get")).isEmpty();
        }

        @Test
        @DisplayName("The bin lists what the user deleted, without the drafts that saving left there")
        void bin_leavesDraftsOut() {
            // Act: list the bin and the drafts.
            service.listMail(MailboxView.TRASH, null, false, null, 50);
            service.listMail(MailboxView.DRAFTS, null, false, null, 50);

            // Assert: only the bin is without drafts.
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .contains("\"inMailbox\":\"f-trash\"", "\"notKeyword\":\"$draft\"");
            assertThat(bench.stalwart.callsOf("Email/query").getLast().path("filter").toString())
                    .doesNotContain("$draft");
        }

        @Test
        @DisplayName("A blocked mail comes as text only, in Blocked and in the bin, and when its marks are not known")
        void blockedMail_isTextOnly() {
            for (String place : List.of("\"mailboxIds\":{\"f-junk\":true},\"keywords\":{}",
                    "\"mailboxIds\":{\"f-trash\":true},\"keywords\":{\"oba-blocked\":true}",
                    "\"mailboxIds\":{\"f-trash\":true}")) {
                // Arrange: with HTML, a picture on another server, a file and an invitation.
                answerMail(place + """
                        ,"textBody":[{"partId":"1","size":40,"type":"text/plain"}],
                        "htmlBody":[{"partId":"2","size":40,"type":"text/html"}],
                        "bodyValues":{"1":{"value":"Pay"},"2":{"value":"<p>Pay<img src='https://t.test/a'></p>"}},
                        "attachments":[{"blobId":"b1","name":"a.pdf","size":12,"type":"application/pdf"},
                          {"blobId":"b2","name":"a.ics","size":12,"type":"text/calendar"}]""");

                // Act
                MailboxMessageResponse mail = service.getMail("own.m1", true, ZoneOffset.UTC);

                // Assert
                assertThat(mail.row().blocked()).isTrue();
                assertThat(mail.text()).isEqualTo("Pay");
                assertThat(mail.html()).isNull();
                assertThat(mail.hasBlockedImages()).isFalse();
                assertThat(mail.attachments()).isEmpty();
                assertThat(mail.invitation()).isNull();
                assertThatThrownBy(() -> service.openAttachment("own.m1", "b1"))
                        .isInstanceOf(ValidationException.class);
                assertThatThrownBy(() -> service.describeAttachment("own.m1", "b1"))
                        .isInstanceOf(ValidationException.class);
            }
            assertThat(bench.stalwart.requests()).noneMatch(request -> request.path().contains("/download/"));
        }

        @Test
        @DisplayName("Another deleted mail opens in the bin as before, also one the server once took for spam")
        void deletedMail_keepsItsFiles() {
            // Arrange: the server's own mark says nothing about where the mail was.
            answerMail("\"mailboxIds\":{\"f-trash\":true},\"keywords\":{\"$junk\":true},"
                    + "\"attachments\":[{\"blobId\":\"b1\",\"name\":\"a.pdf\",\"size\":12}]");

            // Act
            MailboxMessageResponse mail = service.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert
            assertThat(mail.row().blocked()).isFalse();
            assertThat(mail.attachments()).hasSize(1);
        }

        @Test
        @DisplayName("A deleted mail can be read in the bin")
        void deletedMail_isInTheBin() {
            // Arrange: the mail is in the trash.
            answerMail("\"mailboxIds\":{\"f-trash\":true}");

            // Act and Assert: with the folder it is in.
            assertThat(service.getMail("own.m1", false, ZoneOffset.UTC).row().folder()).isEqualTo(MailboxFolder.TRASH);
        }
    }

    @Nested
    @DisplayName("Opening a file")
    class OpenAttachment {

        @Test
        @DisplayName("The file comes with a safe name")
        void file_isOpened() throws IOException {
            // Arrange: a name with a line break and a character that turns the reading direction.
            answerMail("\"mailboxIds\":{\"f-inbox\":true},\"attachments\":[{\"blobId\":\"b1\","
                    + "\"name\":\"a\\r\\n\\u202efdp.exe\",\"size\":3}]");
            bench.stalwart.storeBlob(MailTestBench.AYLA_ACCOUNT, "b1", new StoredBlob("text/html",
                    new byte[]{1, 2, 3}));

            // Act: open it.
            MailFile file = service.openAttachment("own.m1", "b1");

            // Assert: its bytes and its cleaned name.
            try (InputStream content = file.content()) {
                assertThat(content.readAllBytes()).containsExactly(1, 2, 3);
            }
            assertThat(file.name()).isEqualTo("afdp.exe");
        }

        @Test
        @DisplayName("A file of another mail is not found, even in the same mailbox")
        void fileOfAnotherMail_isNotFound() {
            // Arrange: the mail has no file, the mailbox has one.
            answerMail("\"mailboxIds\":{\"f-inbox\":true}");
            bench.stalwart.storeBlob(MailTestBench.AYLA_ACCOUNT, "b2", new StoredBlob("text/plain", new byte[1]));

            // Act and Assert: refused.
            assertThatThrownBy(() -> service.openAttachment("own.m1", "b2")).isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("A file over the limit is refused before it is fetched")
        void oversizedFile_isRefused() {
            // Arrange: a file of 25 MiB and one byte.
            answerMail("\"mailboxIds\":{\"f-inbox\":true},\"attachments\":[{\"blobId\":\"b1\",\"size\":26214401}]");

            // Act and Assert: refused, and no download was started.
            assertThatThrownBy(() -> service.openAttachment("own.m1", "b1")).isInstanceOf(ValidationException.class);
            assertThat(bench.stalwart.requests()).noneMatch(request -> request.path().contains("/download/"));
        }
    }

    @Nested
    @DisplayName("Listing mail")
    class ListMail {

        @Test
        @DisplayName("A received mail shows its sender, and that it is unread")
        void unreadMail_showsItsSender() {
            // Arrange: one unread mail in the inbox.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"from\":[{\"name\":\"Selin Kaya\","
                    + "\"email\":\"selin@out.test\"}],\"subject\":\"Offer\",\"preview\":\"Hello\","
                    + "\"receivedAt\":\"2026-12-24T09:00:00Z\"}]}");

            // Act: list the inbox.
            List<MailboxMessageSummaryResponse> mails = service.listMail(MailboxView.INBOX, null,
                    false, null, 50).items();

            // Assert: the whole row.
            assertThat(mails).containsExactly(new MailboxMessageSummaryResponse("own.m1", MailboxFolder.INBOX, null,
                    new MailboxContactResponse("Selin Kaya", "selin@out.test"), false,
                    Instant.parse("2026-12-24T09:00:00Z"), "Offer", "Hello", true, false, null));
        }

        @Test
        @DisplayName("A sent mail shows who it went to, by address when no name is known")
        void sentMail_showsItsRecipient() {
            // Arrange: a sent mail without a subject.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"from\":[{\"email\":"
                    + "\"ayla@example.test\"}],\"to\":[{\"name\":null,\"email\":\"selin@out.test\"}]}]}");

            // Act: list what was sent.
            MailboxMessageSummaryResponse mail = service.listMail(MailboxView.SENT, null,
                    false, null, 50).items().getFirst();

            // Assert: the recipient, never unread, and an empty subject instead of none.
            assertThat(mail.contact()).isEqualTo(new MailboxContactResponse("selin@out.test", "selin@out.test"));
            assertThat(mail.isOutgoing()).isTrue();
            assertThat(mail.isUnread()).isFalse();
            assertThat(mail.subject()).isEmpty();
        }

        @Test
        @DisplayName("The answer the user gave is read from the marks on the mail")
        void answeredMails_showTheAnswer() {
            // Arrange: one mail replied to, one invitation accepted and one declined.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\",\"m2\",\"m3\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"keywords\":{\"$answered\":true}},"
                    + "{\"id\":\"m2\",\"keywords\":{\"oba-accepted\":true}},"
                    + "{\"id\":\"m3\",\"keywords\":{\"oba-declined\":true}}]}");

            // Act: list the inbox.
            List<MailboxMessageSummaryResponse> mails = service.listMail(MailboxView.INBOX, null,
                    false, null, 50).items();

            // Assert: each answer.
            assertThat(mails).extracting(MailboxMessageSummaryResponse::answer)
                    .containsExactly(MailboxAnswer.REPLIED, MailboxAnswer.ACCEPTED, MailboxAnswer.DECLINED);
        }

        @Test
        @DisplayName("The bin says which of its mails were blocked")
        void bin_tellsBlockedMails() {
            // Arrange: one that was blocked, one that was not.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\",\"m2\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"keywords\":{\"oba-blocked\":true}},"
                    + "{\"id\":\"m2\",\"keywords\":{}}]}");

            // Act
            List<MailboxMessageSummaryResponse> mails = service.listMail(MailboxView.TRASH, null,
                    false, null, 50).items();

            // Assert
            assertThat(mails).extracting(MailboxMessageSummaryResponse::blocked).containsExactly(true, false);
        }

        @Test
        @DisplayName("A shared inbox is read in the shared mailbox and says so")
        void sharedInbox_readsTheSharedMailbox() {
            // Arrange: one mail in info.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\"}]}");

            // Act: open info.
            MailboxMessageSummaryResponse mail = service.listMail(MailboxView.INFO, null,
                    false, null, 50).items().getFirst();

            // Assert: its id leads back to info.
            assertThat(mail.id()).isEqualTo("info.m1");
            assertThat(mail.mailbox()).isEqualTo(MailboxKey.INFO);
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().path("accountId").asString())
                    .isEqualTo(MailTestBench.INFO_ACCOUNT);
        }

        @Test
        @DisplayName("Someone outside a shared mailbox does not see it")
        void notInTheSharedMailbox_throwsNotFound() {
            // Arrange: Berk is in no group.
            bench.signIn(MailTestBench.BERK);

            // Act and Assert: refused before any mail is asked for.
            assertThatThrownBy(() -> service.listMail(MailboxView.INFO, null, false, null, 50))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/query")).isEmpty();
        }

        @Test
        @DisplayName("A page says whether older mail exists, and the next one starts after its last mail")
        void longFolder_comesInPages() {
            // Arrange: three mails for a page of two.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m3\",\"m2\",\"m1\"]}", "{\"ids\":[\"m1\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\"},{\"id\":\"m2\"},{\"id\":\"m3\"}]}");

            // Act: read both pages.
            MailboxMessagePageResponse first = service.listMail(MailboxView.INBOX, null, false, null, 2);
            MailboxMessagePageResponse second = service.listMail(MailboxView.INBOX, null, false,
                    first.items().getLast().id(), 2);

            // Assert: no mail twice and none left out.
            assertThat(first.items()).extracting(MailboxMessageSummaryResponse::id).containsExactly("own.m3", "own.m2");
            assertThat(first.hasOlder()).isTrue();
            assertThat(second.items()).extracting(MailboxMessageSummaryResponse::id).containsExactly("own.m1");
            assertThat(second.hasOlder()).isFalse();
            assertThat(bench.stalwart.callsOf("Email/query").getLast().path("anchor").asString()).isEqualTo("m2");
        }

        @Test
        @DisplayName("A mail of another mailbox does not start a page")
        void mailOfAnotherMailbox_isNoPageStart() {
            // Act and Assert: refused before any mail is asked for.
            assertThatThrownBy(() -> service.listMail(MailboxView.INBOX, null, false, "info.m1", 50))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/query")).isEmpty();
        }

        @Test
        @DisplayName("A folder the mailbox does not have yet is empty")
        void missingFolder_isEmpty() {
            // Act and Assert: nothing was ever archived.
            assertThat(service.listMail(MailboxView.ARCHIVE, null, false, null, 50).items()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Counting mail")
    class CountMail {

        @Test
        @DisplayName("The inbox counts unread mail, the others all mail, and a folder that is not there counts 0")
        void mailboxWithoutLater_countsTheOthers() {
            // Act: count the mail of a mailbox that has no folder for later yet.
            MailboxCountsResponse counts = service.countMail();

            // Assert: the unread mail of the inbox and all mail of the rest.
            assertThat(counts).isEqualTo(new MailboxCountsResponse(4, 0, 2, 3));
        }
    }
}
