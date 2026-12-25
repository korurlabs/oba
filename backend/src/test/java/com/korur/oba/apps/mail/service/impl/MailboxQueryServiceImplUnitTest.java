package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.io.IOException;
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxContactResponse;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessagePageResponse;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.mapper.MailboxMapper;
import com.korur.oba.apps.mail.mapper.MailboxMessageMapper;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Reading the user's mail")
class MailboxQueryServiceImplUnitTest {

    private MailTestBench bench;
    private MailboxQueryServiceImpl service;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        service = new MailboxQueryServiceImpl(bench.accessHelper, bench.validator, new MailboxMapper(),
                new MailboxMessageMapper(), bench.mailClient, bench.loggingService);
    }

    @AfterEach
    void tearDown() {
        bench.close();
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
            List<MailboxMessageSummaryResponse> mails = service.listMail(bench.query(MailboxView.INBOX, null, 50)).items();

            // Assert: the whole row.
            assertThat(mails).containsExactly(new MailboxMessageSummaryResponse("own.m1", MailboxFolder.INBOX, null,
                    new MailboxContactResponse("Selin Kaya", "selin@out.test"), false,
                    Instant.parse("2026-12-24T09:00:00Z"), "Offer", "Hello", true, null));
        }

        @Test
        @DisplayName("A sent mail shows who it went to, by address when no name is known")
        void sentMail_showsItsRecipient() {
            // Arrange: a sent mail without a subject.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"from\":[{\"email\":"
                    + "\"ayla@example.test\"}],\"to\":[{\"name\":null,\"email\":\"selin@out.test\"}]}]}");

            // Act: list what was sent.
            MailboxMessageSummaryResponse mail = service.listMail(bench.query(MailboxView.SENT, null, 50)).items().getFirst();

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
            List<MailboxMessageSummaryResponse> mails = service.listMail(bench.query(MailboxView.INBOX, null, 50)).items();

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
            MailboxMessageSummaryResponse mail = service.listMail(bench.query(MailboxView.INFO, null, 50)).items().getFirst();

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
