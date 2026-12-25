package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailFile;
import com.korur.oba.apps.mail.dto.request.MailboxMessageQueryRequest;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxContactResponse;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.support.StalwartServerStub.StoredBlob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@DisplayName("Reading the user's mail")
class MailboxQueryServiceImplUnitTest {

    private static final String IN_BLOCKED = "\"mailboxIds\":{\"f-junk\":true},\"keywords\":{}";
    private static final String MARKED_IN_THE_BIN =
            "\"mailboxIds\":{\"f-trash\":true},\"keywords\":{\"oba-blocked\":true}";
    private static final String UNKNOWN_IN_THE_BIN = "\"mailboxIds\":{\"f-trash\":true}";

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

        // Unread, from a list, with a script, a picture on another server and a file with a path in its name
        private static final String NEWSLETTER = """
                "mailboxIds":{"f-inbox":true},"from":[{"email":"selin@out.test"}],
                "header:List-Id:asText":"<news.out.test>",
                "textBody":[{"partId":"1","size":40,"type":"text/plain"}],
                "htmlBody":[{"partId":"2","size":40,"type":"text/html"}],
                "bodyValues":{"1":{"value":"Hi"},
                  "2":{"value":"<p>Hi<script>x()</script><img src='https://t.test/a'></p>"}},
                "attachments":[{"blobId":"b1","name":"../offer.pdf","size":12,"type":"application/pdf"}]""";
        private static final String PHOTO = "[{\"partId\":\"1\",\"blobId\":\"t1\",\"size\":2,\"type\":\"text/plain\"},"
                + "{\"partId\":\"2\",\"blobId\":\"b1\",\"size\":3000000,\"name\":\"photo.jpg\","
                + "\"type\":\"image/jpeg\"}]";
        // As Apple Mail sends a photo between two paragraphs: in both bodies and not among the attachments
        private static final String MAIL_WITH_PHOTO = "\"mailboxIds\":{\"f-inbox\":true},\"textBody\":" + PHOTO
                + ",\"htmlBody\":" + PHOTO + ",\"attachments\":[],\"bodyValues\":{\"1\":{\"value\":\"Hi\"}}";

        @Test
        @DisplayName("It has the fields of its row in the list")
        void mail_hasItsRow() {
            // Arrange: a mail in the inbox.
            answerMail(NEWSLETTER);

            // Act: read it.
            MailboxMessageResponse mail = service.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert: the id it was asked for, and its folder.
            assertThat(mail.row().id()).isEqualTo("own.m1");
            assertThat(mail.row().folder()).isEqualTo(MailboxFolder.INBOX);
        }

        @Test
        @DisplayName("Its HTML is filtered, and pictures on other servers are left out")
        void html_isFiltered() {
            // Arrange: a mail with a script and a tracking picture.
            answerMail(NEWSLETTER);

            // Act: read it.
            MailboxMessageResponse mail = service.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert: the text stays, and the reader is told about the picture.
            assertThat(mail.text()).isEqualTo("Hi");
            assertThat(mail.html()).isEqualTo("<p>Hi<img></p>\n");
            assertThat(mail.hasBlockedImages()).isTrue();
        }

        @Test
        @DisplayName("Pictures on other servers are shown when the reader asks for them, and the script is not")
        void remoteImages_areShownOnRequest() {
            // Arrange: the same mail.
            answerMail(NEWSLETTER);

            // Act: read it with its pictures.
            MailboxMessageResponse mail = service.getMail("own.m1", true, ZoneOffset.UTC);

            // Assert: the picture and nothing else.
            assertThat(mail.html()).contains("https://t.test/a").doesNotContain("script");
            assertThat(mail.hasBlockedImages()).isFalse();
        }

        @Test
        @DisplayName("A mail of a list says that nobody reads an answer")
        void mailOfAList_isAutomatic() {
            // Arrange: a mail with the header of a list.
            answerMail(NEWSLETTER);

            // Act and Assert: automatic.
            assertThat(service.getMail("own.m1", false, ZoneOffset.UTC).isAutomatic()).isTrue();
        }

        @Test
        @DisplayName("Its files are named, without the folders of the sender")
        void files_areNamed() {
            // Arrange: a file whose name leads elsewhere.
            answerMail(NEWSLETTER);

            // Act and Assert: a plain name.
            assertThat(service.getMail("own.m1", false, ZoneOffset.UTC).attachments())
                    .containsExactly(new MailboxAttachmentResponse("b1", "offer.pdf",
                            "application/pdf", 12));
        }

        @Test
        @DisplayName("Reading a mail does not mark it as read")
        void mail_staysUnread() {
            // Arrange: an unread mail.
            answerMail(NEWSLETTER);

            // Act and Assert: still unread, and nothing on the server changed.
            assertThat(service.getMail("own.m1", false, ZoneOffset.UTC).row().isUnread()).isTrue();
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @Test
        @DisplayName("A member of a shared mailbox reads its mail in that mailbox")
        void sharedMail_isRead() {
            // Arrange: a mail in info, which Ayla is in.
            answerMail(NEWSLETTER);

            // Act: read it.
            MailboxMessageResponse mail = service.getMail("info.m1", false, ZoneOffset.UTC);

            // Assert: asked for in the shared mailbox.
            assertThat(mail.row().id()).isEqualTo("info.m1");
            assertThat(bench.stalwart.callsOf("Email/get"))
                    .allMatch(call -> MailTestBench.INFO_ACCOUNT.equals(call.path("accountId").asString("")));
        }

        @Test
        @DisplayName("A photo between two paragraphs is one of the files, once")
        void photoInTheText_isAFile() {
            // Arrange: a mail with one.
            answerMail(MAIL_WITH_PHOTO);

            // Act and Assert: listed once.
            assertThat(service.getMail("own.m1", false, ZoneOffset.UTC).attachments())
                    .containsExactly(new MailboxAttachmentResponse("b1", "photo.jpg",
                            "image/jpeg", 3000000));
        }

        @Test
        @DisplayName("The size of a photo does not keep the text away")
        void largePhoto_leavesTheText() {
            // Arrange: a photo larger than the text may be.
            answerMail(MAIL_WITH_PHOTO);

            // Act: read the mail.
            MailboxMessageResponse mail = service.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert: the whole text.
            assertThat(mail.text()).isEqualTo("Hi");
            assertThat(mail.isCut()).isFalse();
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
            assertThatThrownBy(() -> service.getMail("info.m1", false, ZoneOffset.UTC))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/get")).isEmpty();
        }

        @ParameterizedTest(name = "[{index}]")
        @ValueSource(strings = {"", "m1", "own.", "own.a/b", "own.a b", "acc-foreign.m1", "own.\u0000"})
        @DisplayName("An id that is no id never reaches the mail server")
        void malformedId_isNotFound(String id) {
            // Act and Assert: refused before a request.
            assertThatThrownBy(() -> service.getMail(id, false, ZoneOffset.UTC))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/get")).isEmpty();
        }

        @Test
        @DisplayName("A deleted mail opens in the bin with its files, also one the server once took for spam")
        void deletedMail_opens() {
            // Arrange: the server's own mark says nothing about where the mail was.
            answerMail("\"mailboxIds\":{\"f-trash\":true},\"keywords\":{\"$junk\":true},"
                    + "\"attachments\":[{\"blobId\":\"b1\",\"name\":\"a.pdf\",\"size\":12}]");

            // Act: open it.
            MailboxMessageResponse mail = service.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert: an ordinary mail in the bin.
            assertThat(mail.row().folder()).isEqualTo(MailboxFolder.TRASH);
            assertThat(mail.row().blocked()).isFalse();
            assertThat(mail.attachments()).hasSize(1);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {IN_BLOCKED, MARKED_IN_THE_BIN, UNKNOWN_IN_THE_BIN})
        @DisplayName("A blocked mail comes as text only, and nothing of it is downloaded")
        void blockedMail_isTextOnly(String place) {
            // Arrange: with HTML, a picture on another server, a file and an invitation.
            answerMail(place + """
                    ,"textBody":[{"partId":"1","size":40,"type":"text/plain"}],
                    "htmlBody":[{"partId":"2","size":40,"type":"text/html"}],
                    "bodyValues":{"1":{"value":"Pay"},"2":{"value":"<p>Pay<img src='https://t.test/a'></p>"}},
                    "attachments":[{"blobId":"b1","name":"a.pdf","size":12,"type":"application/pdf"},
                      {"blobId":"b2","name":"a.ics","size":12,"type":"text/calendar"}]""");

            // Act: open it, with the pictures.
            MailboxMessageResponse mail = service.getMail("own.m1", true, ZoneOffset.UTC);

            // Assert: what it says, and nothing to click on.
            assertThat(mail.row().blocked()).isTrue();
            assertThat(mail.text()).isEqualTo("Pay");
            assertThat(mail.html()).isNull();
            assertThat(mail.hasBlockedImages()).isFalse();
            assertThat(mail.attachments()).isEmpty();
            assertThat(mail.invitation()).isNull();
            assertThat(bench.stalwart.callsOf("CalendarEvent/parse")).isEmpty();
        }

        @Test
        @DisplayName("An invitation in it is shown with whether the user is free then")
        void invitation_isShown() {
            // Arrange: a mail with one, and an empty calendar.
            bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL);
            bench.stalwart.answerMethod("CalendarEvent/parse",
                    MailTestBench.parsed(MailTestBench.event("e1", "2026-12-28", "needs-action", "")));
            bench.stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[]}");
            bench.stalwart.answerMethod("CalendarEvent/get", "{\"list\":[]}");

            // Act: read it.
            MailboxInvitationResponse invitation = service.getMail("own.m1", false, ZoneOffset.UTC).invitation();

            // Assert: when it is, and that the user can come.
            assertThat(invitation.startsAt()).isEqualTo("2026-12-28T08:00:00Z");
            assertThat(invitation.isFree()).isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"CalendarEvent/query", "CalendarEvent/get"})
        @DisplayName("An invitation is still shown when only the user's calendar cannot be read")
        void refusedCalendar_leavesTheInvitation(String method) {
            // Arrange: the file is read, and the server refuses the calendar.
            answerInvitation();
            bench.stalwart.refuseMethod(method, "serverFail");

            // Act: read the mail.
            MailboxInvitationResponse invitation = service.getMail("own.m1", false, ZoneOffset.UTC).invitation();

            // Assert: when it is, and that Oba does not know whether the user can come.
            assertThat(invitation.startsAt()).isEqualTo("2026-12-28T08:00:00Z");
            assertThat(invitation.isFree()).isNull();
            verify(bench.loggingService).error(any(), eq(LogLayer.SERVICE),
                    eq(MailboxExceptionLogConstant.CALENDAR_UNREADABLE), any(Object[].class));
        }

        @Test
        @DisplayName("An invitation is still shown when another event has a time nobody can read")
        void unreadableOtherEvent_leavesTheInvitation() {
            // Arrange: an event of the user's own that another program wrote wrong.
            answerInvitation();
            bench.stalwart.answerMethod("CalendarEvent/get", MailTestBench.listed(
                    MailTestBench.event("e2", "2026-12-28", "accepted", "").replace("\"utcStart\":\"", "\"utcStart\":\"x")));

            // Act: read the mail.
            MailboxInvitationResponse invitation = service.getMail("own.m1", false, ZoneOffset.UTC).invitation();

            // Assert: the invitation itself is fine.
            assertThat(invitation.startsAt()).isEqualTo("2026-12-28T08:00:00Z");
            assertThat(invitation.isFree()).isNull();
        }

        private void answerInvitation() {
            bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL);
            bench.stalwart.answerMethod("CalendarEvent/parse",
                    MailTestBench.parsed(MailTestBench.event("e1", "2026-12-28", "needs-action", "")));
            bench.stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e2\"]}");
        }

        @Test
        @DisplayName("A mail without an invitation says nothing about one")
        void noInvitation_isNull() {
            // Arrange: a mail with another file.
            answerMail(NEWSLETTER);

            // Act and Assert: null, and the calendar is not asked.
            assertThat(service.getMail("own.m1", false, ZoneOffset.UTC).invitation()).isNull();
            assertThat(bench.stalwart.callsOf("CalendarEvent/parse")).isEmpty();
        }

        @Test
        @DisplayName("A mail can be read although the server refuses its invitation")
        void refusedInvitation_leavesTheMail() {
            // Arrange: the server does not read the file.
            bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL);
            bench.stalwart.refuseMethod("CalendarEvent/parse", "invalidArguments");

            // Act: read the mail.
            MailboxMessageResponse mail = service.getMail("own.m1", false, ZoneOffset.UTC);

            // Assert: the mail without a question.
            assertThat(mail.row().subject()).isEqualTo("Planning");
            assertThat(mail.invitation()).isNull();
        }

        @ParameterizedTest(name = "{0} hours before")
        @ValueSource(longs = {0, 12})
        @DisplayName("A mail can be read although its invitation ends on the last day there is, and that is no failure")
        void endlessInvitation_leavesTheMail(long hoursBefore) {
            // Arrange: the end has no date, or the day after it has none when the calendar is asked.
            long hours = Duration.between(LocalDateTime.parse("2026-12-28T09:00:00"), LocalDateTime.MAX).toHours()
                    - hoursBefore;
            bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL);
            bench.stalwart.answerMethod("CalendarEvent/parse", MailTestBench.parsed(
                    MailTestBench.event("e1", "2026-12-28", "needs-action", "").replace("PT1H", "PT" + hours + "H")));

            // Act and Assert: the mail without a question.
            assertThat(service.getMail("own.m1", false, ZoneOffset.UTC).invitation()).isNull();
            verify(bench.loggingService, never()).error(any(), any(), anyString(), any(Object[].class));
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
        @DisplayName("A photo between two paragraphs can be opened like any other file")
        void photoInTheText_isOpened() throws IOException {
            // Arrange: a photo that is not among the attachments.
            answerMail(GetMail.MAIL_WITH_PHOTO);
            bench.stalwart.storeBlob(MailTestBench.AYLA_ACCOUNT, "b1", new StoredBlob("image/jpeg", new byte[]{7}));

            // Act and Assert: its bytes.
            try (InputStream content = service.openAttachment("own.m1", "b1").content()) {
                assertThat(content.readAllBytes()).containsExactly(7);
            }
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

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {IN_BLOCKED, MARKED_IN_THE_BIN, UNKNOWN_IN_THE_BIN})
        @DisplayName("A file of a blocked mail is not opened")
        void fileOfABlockedMail_isRefused(String place) {
            // Arrange: a mail with a file.
            answerMail(place + ",\"attachments\":[{\"blobId\":\"b1\",\"name\":\"a.pdf\",\"size\":12}]");

            // Act and Assert: refused before a byte is fetched.
            assertThatThrownBy(() -> service.openAttachment("own.m1", "b1")).isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_FILES_BLOCKED.getMessage());
            assertThat(bench.stalwart.requests()).noneMatch(request -> request.path().contains("/download/"));
        }
    }

    @Nested
    @DisplayName("Describing a file")
    class DescribeAttachment {

        @Test
        @DisplayName("A file of a blocked mail is not described, so nothing passes it on")
        void fileOfABlockedMail_isRefused() {
            // Arrange: a mail in Blocked with a file.
            answerMail(IN_BLOCKED + ",\"attachments\":[{\"blobId\":\"b1\",\"name\":\"a.pdf\",\"size\":12}]");

            // Act and Assert: the same answer.
            assertThatThrownBy(() -> service.describeAttachment("own.m1", "b1")).isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_FILES_BLOCKED.getMessage());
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
            List<MailboxMessageSummaryResponse> mails =
                    service.listMail(bench.query(MailboxView.INBOX, null, 50)).items();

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
            MailboxMessageSummaryResponse mail =
                    service.listMail(bench.query(MailboxView.SENT, null, 50)).items().getFirst();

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
            List<MailboxMessageSummaryResponse> mails =
                    service.listMail(bench.query(MailboxView.INBOX, null, 50)).items();

            // Assert: each answer.
            assertThat(mails).extracting(MailboxMessageSummaryResponse::answer)
                    .containsExactly(MailboxAnswer.REPLIED, MailboxAnswer.ACCEPTED, MailboxAnswer.DECLINED);
        }

        @Test
        @DisplayName("A shared inbox is read in the shared mailbox and says so")
        void sharedInbox_readsTheSharedMailbox() {
            // Arrange: one mail in info.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\"}]}");

            // Act: open info.
            MailboxMessageSummaryResponse mail =
                    service.listMail(bench.query(MailboxView.INFO, null, 50)).items().getFirst();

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
            assertThatThrownBy(() -> service.listMail(bench.query(MailboxView.INFO, null, 50)))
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
            MailboxMessagePageResponse first = service.listMail(bench.query(MailboxView.INBOX, null, 2));
            MailboxMessagePageResponse second = service.listMail(bench.query(MailboxView.INBOX, null,
                    first.items().getLast().id(), 2));

            // Assert: no mail twice and none left out.
            assertThat(first.items()).extracting(MailboxMessageSummaryResponse::id).containsExactly("own.m3", "own.m2");
            assertThat(first.hasOlder()).isTrue();
            assertThat(second.items()).extracting(MailboxMessageSummaryResponse::id).containsExactly("own.m1");
            assertThat(second.hasOlder()).isFalse();
            assertThat(bench.stalwart.callsOf("Email/query").getLast().path("anchor").asString()).isEqualTo("m2");
        }

        @Test
        @DisplayName("Unread mail only leaves out what was read")
        void unreadOnly_isPassedOn() {
            // Arrange: ask for the unread mail of the inbox.
            MailboxMessageQueryRequest request = bench.query(MailboxView.INBOX, null, 50);
            request.setUnreadOnly(true);

            // Act: read it.
            service.listMail(request);

            // Assert: the mail server picks it, so a page is full.
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .contains("notKeyword");
        }

        @Test
        @DisplayName("A mail of another mailbox does not start a page")
        void mailOfAnotherMailbox_isNoPageStart() {
            // Act and Assert: refused before any mail is asked for.
            assertThatThrownBy(() -> service.listMail(bench.query(MailboxView.INBOX, null, "info.m1", 50)))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/query")).isEmpty();
        }

        @Test
        @DisplayName("A folder the mailbox does not have yet is empty")
        void missingFolder_isEmpty() {
            // Act and Assert: nothing was ever archived.
            assertThat(service.listMail(bench.query(MailboxView.ARCHIVE, null, 50)).items()).isEmpty();
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"TRASH,true", "DRAFTS,false"})
        @DisplayName("Only the bin leaves out drafts, which saving left there")
        void bin_leavesDraftsOut(MailboxView view, boolean isWithoutDrafts) {
            // Act: list the view.
            service.listMail(bench.query(view, null, 50));

            // Assert: by the mark of a draft.
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().path("filter").toString()
                    .contains("\"notKeyword\":\"$draft\"")).isEqualTo(isWithoutDrafts);
        }

        @Test
        @DisplayName("The bin says which of its mails were blocked")
        void bin_tellsBlockedMails() {
            // Arrange: one that was blocked, one that was not.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\",\"m2\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"keywords\":{\"oba-blocked\":true}},"
                    + "{\"id\":\"m2\",\"keywords\":{}}]}");

            // Act: list the bin.
            List<MailboxMessageSummaryResponse> mails = service.listMail(bench.query(MailboxView.TRASH, null, 50))
                    .items();

            // Assert: each by its own mark.
            assertThat(mails).extracting(MailboxMessageSummaryResponse::blocked).containsExactly(true, false);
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
