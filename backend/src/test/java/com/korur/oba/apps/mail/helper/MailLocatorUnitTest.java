package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.io.IOException;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Finding the mail an id means")
class MailLocatorUnitTest {

    private MailTestBench bench;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private void mailIn(String folderId) {
        bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"" + folderId
                + "\":true}}]}");
    }

    @Nested
    @DisplayName("Finding a mail")
    class Find {

        @Test
        @DisplayName("The id names the mailbox and the mail")
        void mail_isFoundInItsMailbox() {
            // Arrange: a sent mail in info.
            mailIn("f-sent");

            // Act: find it.
            FoundMail mail = bench.mailLocator.find(bench.accessHelper.open(), "info.m1");

            // Assert: where it is.
            assertThat(mail.location().mailbox()).isEqualTo(MailboxKey.INFO);
            assertThat(mail.location().accountId()).isEqualTo(MailTestBench.INFO_ACCOUNT);
            assertThat(mail.folder()).isEqualTo(MailboxFolder.SENT);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"sales.m1", "own.a/b", "m1"})
        @DisplayName("An id of a mailbox the user is not in, or that is none, is not found without asking the server")
        void foreignId_isNotFound(String mailId) {
            // Act and Assert: Ayla is not in sales.
            assertThatThrownBy(() -> bench.mailLocator.find(bench.accessHelper.open(), mailId))
                    .isInstanceOf(NotFoundException.class);
            assertThat(bench.stalwart.callsOf("Email/get")).isEmpty();
        }

        @Test
        @DisplayName("A mail that does not exist is not found")
        void unknownMail_isNotFound() {
            // Arrange: the server has none.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[],\"notFound\":[\"m1\"]}");

            // Act and Assert: the same answer as for a deleted one.
            assertThatThrownBy(() -> bench.mailLocator.find(bench.accessHelper.open(), "own.m1"))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("A deleted mail is not found")
        void deletedMail_isNotFound() {
            // Arrange: in the bin.
            mailIn("f-trash");

            // Act and Assert: gone for the web app.
            assertThatThrownBy(() -> bench.mailLocator.find(bench.accessHelper.open(), "own.m1"))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Reading what an id means")
    class Locate {

        @Test
        @DisplayName("The mailbox and the mail are read without asking the server")
        void id_isRead() {
            // Act: read the id of a mail in info.
            MailLocation location = bench.mailLocator.locate(bench.accessHelper.open(), "info.m1");

            // Assert: where it would be.
            assertThat(location.accountId()).isEqualTo(MailTestBench.INFO_ACCOUNT);
            assertThat(location.emailId()).isEqualTo("m1");
            assertThat(bench.stalwart.callsOf("Email/get")).isEmpty();
        }

        @Test
        @DisplayName("An id of a mailbox the user is not in is not found")
        void foreignId_isNotFound() {
            // Act and Assert: Ayla is not in sales.
            assertThatThrownBy(() -> bench.mailLocator.locate(bench.accessHelper.open(), "sales.m1"))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Finding the draft a mail continues")
    class FindDraft {

        @Test
        @DisplayName("A mail that was never saved has none, and the server is not asked")
        void noId_findsNothing() {
            // Act and Assert: written in one go.
            assertThat(bench.mailLocator.findDraft(bench.accessHelper.open(), null)).isEmpty();
            assertThat(bench.stalwart.callsOf("Email/get")).isEmpty();
        }

        @Test
        @DisplayName("A draft of the user's own is found")
        void ownDraft_isFound() {
            // Arrange: a draft that was saved before.
            mailIn("f-drafts");

            // Act and Assert: that draft.
            assertThat(bench.mailLocator.findDraft(bench.accessHelper.open(), "own.m1").orElseThrow().email().id())
                    .isEqualTo("m1");
        }

        @Test
        @DisplayName("A received mail is not found, because the new text would take its place")
        void receivedMail_isNotFound() {
            // Arrange: a mail in the inbox.
            mailIn("f-inbox");

            // Act and Assert: the answer for a mail that is not there.
            assertThatThrownBy(() -> bench.mailLocator.findDraft(bench.accessHelper.open(), "own.m1"))
                    .isInstanceOf(NotFoundException.class);
        }
    }
}
