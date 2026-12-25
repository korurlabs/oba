package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxContactResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Mapping a mail for the Mail app")
class MailboxMessageMapperUnitTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant DATE = Instant.parse("2026-12-24T09:00:00Z");
    private static final StalwartAccount AYLA = new StalwartAccount("acc-ayla", "ayla@example.test", true);
    private static final StalwartAccount INFO = new StalwartAccount("acc-info", "info@example.test", false);
    private static final StalwartEmailAddress SELIN = new StalwartEmailAddress("Selin Kaya", "selin@out.test");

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
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.INFO, INFO, MailboxFolder.INBOX,
                    email);

            // Assert: every field.
            assertThat(row.id()).isEqualTo("info.m1");
            assertThat(row.folder()).isEqualTo(MailboxFolder.INBOX);
            assertThat(row.mailbox()).isEqualTo(MailboxKey.INFO);
            assertThat(row.contact()).isEqualTo(new MailboxContactResponse("Selin Kaya", "selin@out.test"));
            assertThat(row.isOutgoing()).isFalse();
            assertThat(row.date()).isEqualTo(DATE);
            assertThat(row.subject()).isEqualTo("Offer");
            assertThat(row.preview()).isEqualTo("Hello");
            assertThat(row.isUnread()).isTrue();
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
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.OWN, AYLA, folder, email);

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
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.INFO, INFO, MailboxFolder.INBOX,
                    email);

            // Assert: received and unread.
            assertThat(row.isOutgoing()).isFalse();
            assertThat(row.isUnread()).isTrue();
        }

        @ParameterizedTest(name = "{0} from {1}: {2}")
        @CsvSource({"ARCHIVE,ayla@example.test,true", "ARCHIVE,selin@out.test,false", "SENT,ayla@example.test,true",
                "DRAFTS,ayla@example.test,true"})
        @DisplayName("What the user's side wrote is outgoing in Sent, in Drafts and once it is archived")
        void writtenByTheUser_isOutgoing(MailboxFolder folder, String sender, boolean isOutgoing) {
            // Arrange: a mail to Berk that was never marked as read.
            StalwartEmail email = email("m1", List.of(new StalwartEmailAddress(null, sender)),
                    List.of(new StalwartEmailAddress("Berk", "berk@example.test")), Map.of());

            // Act: map it.
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.OWN, AYLA, folder, email);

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
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.OWN, AYLA, MailboxFolder.DRAFTS,
                    email);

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
            MailboxMessageSummaryResponse row = mapper.toSummaryResponse(MailboxKey.OWN, AYLA, MailboxFolder.INBOX,
                    email);

            // Assert: its answer, or none.
            assertThat(row.answer()).isEqualTo(answer);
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
            MailboxMessagePageResponse page = mapper.toPageResponse(MailboxView.INBOX, AYLA, emails, limit);

            // Assert: as many as fit, newest first.
            assertThat(page.items()).hasSize(shown);
            assertThat(page.items().getFirst().id()).isEqualTo("own.m2");
            assertThat(page.hasOlder()).isEqualTo(hasOlder);
        }
    }

    private StalwartEmail email(String id, List<StalwartEmailAddress> from, List<StalwartEmailAddress> to,
                                Map<String, Boolean> keywords) {
        return JSON.convertValue(Map.of("id", id, "from", from, "to", to, "keywords", keywords, "subject", "Offer",
                "preview", "Hello", "receivedAt", DATE), StalwartEmail.class);
    }
}
