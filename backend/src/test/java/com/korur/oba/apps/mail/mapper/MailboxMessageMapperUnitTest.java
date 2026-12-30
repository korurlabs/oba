package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailContent;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxContactResponse;
import com.korur.oba.apps.mail.dto.response.MailboxInvitationResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.dto.response.MailboxReplyAllResponse;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartDuration;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Mapping a mail for the Mail app")
class MailboxMessageMapperUnitTest {

    private static final MailboxInvitationResponse INVITATION = MailboxInvitationResponse.builder().isFree(true)
            .build();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant DATE = Instant.parse("2026-12-24T09:00:00Z");
    private static final StalwartAccount AYLA = new StalwartAccount("acc-ayla", "ayla@example.test", true);
    private static final StalwartAccount INFO = new StalwartAccount("acc-info", "info@example.test", false);
    private static final OpenMailboxes MAILBOXES = new OpenMailboxes("token", Map.of(MailboxKey.OWN, AYLA,
            MailboxKey.INFO, INFO));
    private static final StalwartEmailAddress SELIN = new StalwartEmailAddress("Selin Skills", "selin@out.test");

    private final MailboxMessageMapper mapper = new MailboxMessageMapper();

    @Nested
    @DisplayName("A row of a list")
    class ToSummaryResponse {

        @Test
        @DisplayName("Every field comes from the mail")
        void fullMail_fillsEveryField() {
            // Arrange: an unread mail in the shared inbox that was replied to.
            StalwartEmail email = email("m1", List.of(SELIN), List.of(), Map.of("$answered", true));

            // Act: map it.
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.INFO, MAILBOXES,
                    MailboxFolder.INBOX, email);

            // Assert: every field.
            assertThat(row.id()).isEqualTo("info.m1");
            assertThat(row.folder()).isEqualTo(MailboxFolder.INBOX);
            assertThat(row.mailbox()).isEqualTo(MailboxKey.INFO);
            assertThat(row.contact()).isEqualTo(new MailboxContactResponse("Selin Skills", "selin@out.test"));
            assertThat(row.isOutgoing()).isFalse();
            assertThat(row.date()).isEqualTo(DATE);
            assertThat(row.subject()).isEqualTo("Offer");
            assertThat(row.preview()).isEqualTo("Hello");
            assertThat(row.isUnread()).isTrue();
            assertThat(row.isBlocked()).isFalse();
            assertThat(row.answer()).isEqualTo(MailboxAnswer.REPLIED);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = MailboxFolder.class, names = {"INBOX", "LATER", "BLOCKED"})
        @DisplayName("A mail that arrived from the user's own address was still received")
        void ownAddressAsSender_isReceived(MailboxFolder folder) {
            // Arrange: a mail to oneself, or one that forges the address.
            StalwartEmail email = email("m1", List.of(new StalwartEmailAddress("Ayla", "ayla@example.test")),
                    List.of(SELIN), Map.of());

            // Act: map it.
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.OWN, MAILBOXES, folder, email);

            // Assert: the sender is shown, and it is unread as the menu counts it.
            assertThat(row.isOutgoing()).isFalse();
            assertThat(row.isUnread()).isTrue();
            assertThat(row.contact().address()).isEqualTo("ayla@example.test");
        }

        @Test
        @DisplayName("A form that writes from info to info is unread mail of the shared inbox")
        void sharedAddressAsSender_isReceived() {
            // Arrange: the sender is the shared mailbox itself.
            StalwartEmail email = email("m1", List.of(new StalwartEmailAddress(null, "info@example.test")),
                    List.of(), Map.of());

            // Act: map it.
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.INFO, MAILBOXES,
                    MailboxFolder.INBOX, email);

            // Assert: received and unread.
            assertThat(row.isOutgoing()).isFalse();
            assertThat(row.isUnread()).isTrue();
        }

        @ParameterizedTest(name = "{0} from {1}: {2}")
        @CsvSource({"ARCHIVE,ayla@example.test,true", "ARCHIVE,selin@out.test,false",
                "TRASH,ayla@example.test,true", "TRASH,selin@out.test,false",
                "SENT,ayla@example.test,true", "DRAFTS,ayla@example.test,true"})
        @DisplayName("What the user's side wrote is outgoing in Sent, in Drafts and once it is archived or deleted")
        void writtenByTheUser_isOutgoing(MailboxFolder folder, String sender, boolean isOutgoing) {
            // Arrange: a mail to Berk that was never marked as read.
            StalwartEmail email = email("m1", List.of(new StalwartEmailAddress(null, sender)),
                    List.of(new StalwartEmailAddress("Berk", "berk@example.test")), Map.of());

            // Act: map it.
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.OWN, MAILBOXES, folder, email);

            // Assert: an outgoing mail is never unread.
            assertThat(row.isOutgoing()).isEqualTo(isOutgoing);
            assertThat(row.isUnread()).isEqualTo(!isOutgoing);
        }

        @Test
        @DisplayName("A draft nobody is named in yet has an empty contact, subject and preview")
        void emptyDraft_hasNoContact() {
            // Arrange: a draft without anything.
            StalwartEmail email = JSON.convertValue(Map.of("id", "m1"), StalwartEmail.class);

            // Act: map it.
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.OWN, MAILBOXES,
                    MailboxFolder.DRAFTS, email);

            // Assert: empty texts, and no mailbox because it is the user's own.
            assertThat(row.contact()).isEqualTo(new MailboxContactResponse("", ""));
            assertThat(row.subject()).isEmpty();
            assertThat(row.preview()).isEmpty();
            assertThat(row.mailbox()).isNull();
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"$answered,REPLIED", "oba-accepted,ACCEPTED", "oba-declined,DECLINED", "$flagged,"})
        @DisplayName("The answer the user gave is read from the marks on the mail")
        void markedMail_showsTheAnswer(String keyword, MailboxAnswer answer) {
            // Arrange: a mail with the mark.
            StalwartEmail email = email("m1", List.of(SELIN), List.of(), Map.of(keyword, true));

            // Act: map it.
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.OWN, MAILBOXES,
                    MailboxFolder.INBOX, email);

            // Assert: its answer, or none.
            assertThat(row.answer()).isEqualTo(answer);
        }

        @Test
        @DisplayName("A deleted mail that was blocked says so, and was received")
        void blockedMailInTheBin_isBlocked() {
            // Arrange: it forges the user's own address.
            StalwartEmail email = email("m1", List.of(new StalwartEmailAddress("Ayla", "ayla@example.test")),
                    List.of(), Map.of("oba-blocked", true));

            // Act: map it.
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.OWN, MAILBOXES,
                    MailboxFolder.TRASH, email);

            // Assert: dangerous, and not the user's own.
            assertThat(row.isBlocked()).isTrue();
            assertThat(row.isOutgoing()).isFalse();
        }
    }

    @Nested
    @DisplayName("A page")
    class ToPageResponse {

        @ParameterizedTest(name = "{0} per page: {1} shown")
        @CsvSource({"1,1,true", "2,2,false", "5,2,false"})
        @DisplayName("One mail more than fits says that there are older ones, and is not shown")
        void twoMails_fitOrNot(int limit, int shown, boolean hasOlder) {
            // Arrange: two mails.
            List<StalwartEmail> emails = List.of(email("m2", List.of(SELIN), List.of(), Map.of()),
                    email("m1", List.of(SELIN), List.of(), Map.of()));

            // Act: map them for that size.
            MailboxMessagePageResponse page = mapper.toPageResponse(MailboxView.INBOX, MAILBOXES, emails, limit);

            // Assert: as many as fit, newest first.
            assertThat(page.items()).hasSize(shown);
            assertThat(page.items().getFirst().id()).isEqualTo("own.m2");
            assertThat(page.hasOlder()).isEqualTo(hasOlder);
        }
    }

    @Nested
    @DisplayName("A whole mail")
    class ToMessageResponse {

        @Test
        @DisplayName("Every field comes from the mail and its filtered content")
        void fullMail_fillsEveryField() {
            // Arrange: a mail with a file whose name holds a path.
            StalwartEmail email = mail(Map.of("attachments", List.of(Map.of("blobId", "b1", "name", "../offer.pdf",
                    "size", 12, "type", "application/pdf"))));

            // Act: map it with its content.
            MailboxMessageResponse mail = map(email, new MailContent("Hi", "<p>Hi</p>", true, true));

            // Assert: every field.
            assertThat(mail.row()).isEqualTo(mapper.toSummaryResponse(MailboxKey.OWN, MAILBOXES, MailboxFolder.LATER,
                    email));
            assertThat(mail.from()).isEqualTo(MailboxKey.OWN);
            assertThat(mail.text()).isEqualTo("Hi");
            assertThat(mail.html()).isEqualTo("<p>Hi</p>");
            assertThat(mail.hasBlockedImages()).isTrue();
            assertThat(mail.isCut()).isTrue();
            assertThat(mail.isAutomatic()).isFalse();
            assertThat(mail.attachments()).containsExactly(new MailboxAttachmentResponse("b1", "offer.pdf",
                    "application/pdf", 12));
            assertThat(mail.invitation()).isEqualTo(INVITATION);
        }

        @Test
        @DisplayName("Everybody the mail names is shown, with whom a plain answer and one to everybody goes to")
        void recipients_areShown() {
            // Arrange: to Ayla and Berk, with somebody in Cc who has no name.
            StalwartEmail email = mail(Map.of("to", List.of(Map.of("name", "Ayla", "email", "ayla@example.test"),
                    Map.of("name", "Berk", "email", "berk@example.test")), "cc",
                    List.of(Map.of("email", "can@out.test"))));

            // Act: map it.
            MailboxMessageResponse mail = map(email, new MailContent("", null, false, false));

            // Assert: Ayla is shown and does not answer herself.
            MailboxContactResponse selin = new MailboxContactResponse("Selin Skills", "selin@out.test");
            MailboxContactResponse berk = new MailboxContactResponse("Berk", "berk@example.test");
            MailboxContactResponse can = new MailboxContactResponse("can@out.test", "can@out.test");
            assertThat(mail.to()).containsExactly(new MailboxContactResponse("Ayla", "ayla@example.test"), berk);
            assertThat(mail.cc()).containsExactly(can);
            assertThat(mail.replyTo()).containsExactly(selin);
            assertThat(mail.replyAll()).isEqualTo(MailboxReplyAllResponse.builder()
                    .to(List.of(selin, berk)).cc(List.of(can)).build());
        }

        @Test
        @DisplayName("A blocked mail shows whom it was for, and nobody to answer")
        void blockedMail_hasNobodyToAnswer() {
            // Act: map a mail in Blocked.
            MailboxMessageResponse mail = mapper.toMessageResponse(found(MailboxKey.OWN, MailboxFolder.BLOCKED,
                    "selin@out.test"), MAILBOXES, new MailContent("", null, false, false), null);

            // Assert: nothing that leads to an answer.
            assertThat(mail.to()).isEmpty();
            assertThat(mail.replyTo()).isNull();
            assertThat(mail.replyAll()).isNull();
        }

        @ParameterizedTest(name = "{0}={1}: {2}")
        @CsvSource({"header:List-Id:asText,<news.out.test>,true", "header:Auto-Submitted:asText,auto-replied,true",
                "header:Auto-Submitted:asText,No,false"})
        @DisplayName("A list and a system are automatic, a mail that says a person sent it is not")
        void header_decidesWhetherItIsAutomatic(String header, String value, boolean isAutomatic) {
            // Act and Assert: read from the header.
            assertThat(map(mail(Map.of(header, value)), new MailContent("", null, false, false)).isAutomatic())
                    .isEqualTo(isAutomatic);
        }

        @Test
        @DisplayName("A mail from an address nobody reads is automatic")
        void noreplySender_isAutomatic() {
            // Arrange: no header says so.
            StalwartEmail email = email("m1", List.of(new StalwartEmailAddress(null, "NoReply@out.test")), List.of(),
                    Map.of());

            // Act and Assert: the address does.
            assertThat(map(email, new MailContent("", null, false, false)).isAutomatic()).isTrue();
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"Info@example.test,INFO", "ayla@example.test,OWN", "old-name@example.test,OWN"})
        @DisplayName("A draft goes on with the mailbox it is from, and with the user's own when that is none of theirs")
        void draft_goesOnWithItsSender(String address, MailboxKey expected) {
            // Arrange: a draft from that address.
            FoundMail draft = found(MailboxKey.OWN, MailboxFolder.DRAFTS, address);

            // Act and Assert: its mailbox.
            assertThat(mapper.toMessageResponse(draft, MAILBOXES, new MailContent("", null, false, false), null)
                    .from()).isEqualTo(expected);
        }

        @Test
        @DisplayName("A mail that arrived in info is forwarded from info")
        void receivedMail_isForwardedFromWhereItArrived() {
            // Arrange: a customer wrote to info.
            FoundMail mail = found(MailboxKey.INFO, MailboxFolder.INBOX, "selin@out.test");

            // Act and Assert: not from the user's personal address.
            assertThat(mapper.toMessageResponse(mail, MAILBOXES, new MailContent("", null, false, false), null)
                    .from()).isEqualTo(MailboxKey.INFO);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"", "pdf", "text/html; charset=x"})
        @DisplayName("A file with a type that is none gets the type of unknown files")
        void strangeType_isUnknown(String type) {
            // Arrange: a file as the sender described it.
            StalwartEmail email = mail(Map.of("attachments", List.of(Map.of("blobId", "b1", "name", "offer.pdf",
                    "size", 12, "type", type))));

            // Act and Assert: nothing of it is passed on.
            assertThat(map(email, new MailContent("", null, false, false)).attachments().getFirst().contentType())
                    .isEqualTo("application/octet-stream");
        }

        private FoundMail found(MailboxKey key, MailboxFolder folder, String address) {
            return new FoundMail(new MailLocation(key, MAILBOXES.accounts().get(key).id(), "m1"), folder,
                    new MailFolders(List.of()), email("m1", List.of(new StalwartEmailAddress(null, address)),
                            List.of(), Map.of()));
        }

        private MailboxMessageResponse map(StalwartEmail email, MailContent content) {
            FoundMail found = new FoundMail(new MailLocation(MailboxKey.OWN, "acc-ayla", "m1"), MailboxFolder.LATER,
                    new MailFolders(List.of()), email);
            return mapper.toMessageResponse(found, MAILBOXES, content, INVITATION);
        }

        private StalwartEmail mail(Map<String, Object> fields) {
            Map<String, Object> all = new HashMap<>(fields);
            all.put("id", "m1");
            all.put("from", List.of(SELIN));
            return JSON.convertValue(all, StalwartEmail.class);
        }
    }

    private StalwartEmail email(String id, List<StalwartEmailAddress> from, List<StalwartEmailAddress> to,
                                Map<String, Boolean> keywords) {
        return JSON.convertValue(Map.of("id", id, "from", from, "to", to, "keywords", keywords, "subject", "Offer",
                "preview", "Hello", "receivedAt", DATE), StalwartEmail.class);
    }

    @Nested
    @DisplayName("An invitation")
    class ToInvitationResponse {

        @Test
        @DisplayName("One with a time has instants and no date")
        void timedEvent_hasInstants() {
            // Arrange: an hour.
            Instant start = Instant.parse("2027-01-11T09:00:00Z");
            Instant end = Instant.parse("2027-01-11T10:00:00Z");

            // Act and Assert: every field.
            assertThat(mapper.toInvitationResponse(new StalwartCalendarEvent("e1", "u1", "Demo", null, null, start, end,
                    null, null, false, null, null, null, null, null), true))
                    .isEqualTo(new MailboxInvitationResponse(false, start, end, null, null, true));
        }

        @Test
        @DisplayName("One of whole days has dates and no time")
        void wholeDays_haveDates() {
            // Act and Assert: the first and the last of two days.
            assertThat(mapper.toInvitationResponse(new StalwartCalendarEvent("e1", "u1", "Demo", null, null,
                    Instant.parse("2027-01-11T00:00:00Z"), Instant.parse("2027-01-13T00:00:00Z"),
                    LocalDateTime.parse("2027-01-11T00:00:00"), StalwartDuration.parse("P2D"), true, null, null, null,
                    null, null), false))
                    .isEqualTo(new MailboxInvitationResponse(true, null, null, LocalDate.parse("2027-01-11"),
                            LocalDate.parse("2027-01-12"), false));
        }
    }
}
