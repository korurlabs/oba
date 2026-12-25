package com.korur.oba.apps.mail.helper;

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
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.request.MailboxFileRequest;
import com.korur.oba.apps.mail.dto.request.MailboxReplyRequest;
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Putting a mail together")
class MailComposeHelperUnitTest {

    private static final StalwartIdentity AYLA = new StalwartIdentity("i1", "Ayla", "ayla@example.test");
    private static final UUID SEND_ID = UUID.fromString("0f2b6a9e-51c4-4b7e-8d2a-6a1f0e9b7c55");

    private MailTestBench bench;
    private MailComposeHelper helper;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        helper = new MailComposeHelper(bench.submissionClient, bench.validator, bench.loggingService);
        bench.stalwart.answerMethod("Identity/get",
                "{\"list\":[{\"id\":\"i1\",\"name\":\"Ayla\",\"email\":\"ayla@example.test\"}]}");
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("Finding the sender")
    class FindSender {

        @Test
        @DisplayName("The user writes from the address the server lists for their mailbox")
        void ownMailbox_isTheSender() {
            // Act and Assert: Ayla's own.
            assertThat(helper.findSender(bench.accessHelper.open(), MailboxKey.OWN)).isEqualTo(AYLA);
        }

        @ParameterizedTest
        @EnumSource(value = MailboxKey.class, names = {"INFO", "SALES"})
        @DisplayName("Of info the server lists no address for her, and in sales she is not")
        void otherSender_isRefused(MailboxKey mailbox) {
            // Arrange: the mailboxes Ayla is in.
            OpenMailboxes mailboxes = bench.accessHelper.open();

            // Act and Assert: neither is hers to write from.
            assertThatThrownBy(() -> helper.findSender(mailboxes, mailbox)).isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("Finding the sender of a reply")
    class FindReplySender {

        @Test
        @DisplayName("A mail the user sent from info is followed up from info, not from their own address")
        void mailFromInfo_isFollowedUpFromInfo() {
            // Arrange: the server lets Ayla send from info too.
            allowInfo();

            // Act: find who the reply is from.
            StalwartIdentity sender = helper.findReplySender(bench.accessHelper.open(), sent("info@example.test"),
                    true);

            // Assert: not Ayla's personal address.
            assertThat(sender.email()).isEqualTo("info@example.test");
        }

        @Test
        @DisplayName("A reply is refused when the user may no longer send from the address")
        void lostRight_isRefused() {
            // Arrange: Ayla still reads info, but the server lists only her own address.
            OpenMailboxes mailboxes = bench.accessHelper.open();

            // Act and Assert: no reply at all.
            assertThatThrownBy(() -> helper.findReplySender(mailboxes, sent("info@example.test"), true))
                    .isExactlyInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("A reply is refused when the user is no longer in the mailbox")
        void leftMailbox_isRefused() {
            // Arrange: Ayla is not in sales.
            OpenMailboxes mailboxes = bench.accessHelper.open();

            // Act and Assert: no reply at all.
            assertThatThrownBy(() -> helper.findReplySender(mailboxes, sent("sales@example.test"), true))
                    .isExactlyInstanceOf(ValidationException.class);
        }

        private void allowInfo() {
            bench.stalwart.answerMethod("Identity/get",
                    "{\"list\":[{\"id\":\"i1\",\"name\":\"Ayla\",\"email\":\"ayla@example.test\"},"
                            + "{\"id\":\"i2\",\"name\":\"Info\",\"email\":\"info@example.test\"}]}");
        }

        private FoundMail sent(String address) {
            StalwartEmail email = JsonMapper.builder().build().convertValue(Map.of("id", "m1",
                    "from", List.of(Map.of("email", address)), "to", List.of(Map.of("email", "berk@example.test"))),
                    StalwartEmail.class);
            return new FoundMail(new MailLocation(MailboxKey.OWN, "acc-ayla", "m1"), MailboxFolder.SENT,
                    new MailFolders(List.of()), email);
        }
    }

    @Nested
    @DisplayName("Writing a new mail")
    class BuildMail {

        @Test
        @DisplayName("It starts as a draft, with the id it is found by and cleaned file names")
        void mail_carriesWhatWasWritten() {
            // Arrange: a mail with a file whose name leads elsewhere.
            MailboxWriteRequest request = new MailboxWriteRequest(SEND_ID, MailboxKey.OWN, " berk@example.test ",
                    "Offer", "Hello", null, List.of(new MailboxFileRequest("b1", "../offer.pdf", "application/pdf")));

            // Act: build it.
            StalwartNewEmail mail = helper.buildMail(request, SEND_ID, AYLA, "f-drafts");

            // Assert: every part of it.
            assertThat(mail.messageId()).containsExactly(SEND_ID + "@example.test");
            assertThat(mail.mailboxIds()).isEqualTo(Map.of("f-drafts", true));
            assertThat(mail.keywords()).containsEntry("$draft", true);
            assertThat(mail.from()).containsExactly(new StalwartEmailAddress("Ayla", "ayla@example.test"));
            assertThat(mail.to()).containsExactly(new StalwartEmailAddress(null, "berk@example.test"));
            assertThat(mail.subject()).isEqualTo("Offer");
            assertThat(mail.bodyValues()).isEqualTo(Map.of("text", Map.of("value", "Hello")));
            assertThat(mail.attachments()).containsExactly(Map.of("blobId", "b1", "type", "application/pdf",
                    "name", "offer.pdf", "disposition", "attachment"));
        }

        @Test
        @DisplayName("A draft may have no recipient, and gets no id of its own")
        void draft_mayBeIncomplete() {
            // Arrange: only a text so far.
            MailboxWriteRequest request = new MailboxWriteRequest(null, MailboxKey.OWN, " ", "", "Hello", null,
                    List.of());

            // Act: build it.
            StalwartNewEmail mail = helper.buildMail(request, null, AYLA, "f-drafts");

            // Assert: nothing made up.
            assertThat(mail.to()).isEmpty();
            assertThat(mail.messageId()).isNull();
        }
    }

    @Nested
    @DisplayName("Writing a reply")
    class BuildReply {

        private final MailboxReplyRequest request = new MailboxReplyRequest(SEND_ID, "Thanks", List.of());

        private StalwartEmail received(String fields) {
            return JsonMapper.builder().build().readValue("{\"id\":\"m1\",\"messageId\":[\"m@other.test\"],"
                    + "\"references\":[\"first@other.test\"],\"from\":[{\"email\":\"can@other.test\"}],"
                    + "\"to\":[{\"email\":\"ayla@example.test\"}]" + fields + "}", StalwartEmail.class);
        }

        @Test
        @DisplayName("It goes to the sender, in the same conversation")
        void reply_staysInTheConversation() {
            // Act: answer a mail.
            StalwartNewEmail reply = helper.buildReply(request, received(",\"subject\":\"Offer\""), false, AYLA,
                    "f-drafts");

            // Assert: other mail programs find the conversation by these ids.
            assertThat(reply.to()).containsExactly(new StalwartEmailAddress(null, "can@other.test"));
            assertThat(reply.subject()).isEqualTo("Re: Offer");
            assertThat(reply.inReplyTo()).containsExactly("m@other.test");
            assertThat(reply.references()).containsExactly("first@other.test", "m@other.test");
        }

        @ParameterizedTest(name = "own mail {0}: to {1}")
        @CsvSource({"false,team@other.test", "true,ayla@example.test"})
        @DisplayName("A reply address goes before the sender's, and the reply to an own mail to its recipient")
        void recipient_isTheOneToAnswer(boolean isOwnMail, String recipient) {
            // Arrange: a mail that asks for answers elsewhere.
            StalwartEmail mail = received(",\"replyTo\":[{\"email\":\"team@other.test\"}]");

            // Act and Assert: whom it goes to.
            assertThat(helper.buildReply(request, mail, isOwnMail, AYLA, "f-drafts").to())
                    .containsExactly(new StalwartEmailAddress(null, recipient));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(value = {"RE: Offer|RE: Offer", "null|Re:"}, delimiter = '|', nullValues = "null")
        @DisplayName("The subject gets its Re: only once, also when there is none")
        void subject_isMarkedOnce(String subject, String expected) {
            // Arrange: marked already, or missing.
            String field = "";
            if (subject != null) {
                field = ",\"subject\":\"" + subject + "\"";
            }

            // Act and Assert: one mark.
            assertThat(helper.buildReply(request, received(field), false, AYLA, "f-drafts").subject())
                    .isEqualTo(expected);
        }

        @Test
        @DisplayName("A line break in a foreign subject starts no header")
        void subjectWithLineBreak_staysOneLine() {
            // Arrange: a subject that would add a recipient.
            StalwartEmail mail = received(",\"subject\":\"Offer\\r\\nBcc: berk@example.test\"");

            // Act and Assert: it is only words.
            assertThat(helper.buildReply(request, mail, false, AYLA, "f-drafts").subject())
                    .isEqualTo("Re: Offer Bcc: berk@example.test");
        }

        @Test
        @DisplayName("Somebody the mail names twice gets one reply, at the address as they wrote it")
        void repeatedAddress_isAnsweredOnce() {
            // Arrange: twice the same address, with other capitals and a line break in the name.
            StalwartEmail mail = received(",\"replyTo\":[{\"name\":\"Can\\nBcc: x\",\"email\":\"Can@Other.test\"},"
                    + "{\"email\":\"can@other.test\"},{\"email\":\"team@other.test\"}]");

            // Act and Assert: each once, in order.
            assertThat(helper.buildReply(request, mail, false, AYLA, "f-drafts").to())
                    .containsExactly(new StalwartEmailAddress("Can Bcc: x", "Can@Other.test"),
                            new StalwartEmailAddress(null, "team@other.test"));
        }
    }
}
