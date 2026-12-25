package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("What became of a mail that was handed over")
class MailSentHelperUnitTest {

    private static final StalwartNewEmail EMAIL = StalwartNewEmail.builder().messageId(List.of("send-1@example.test"))
            .mailboxIds(Map.of("f-drafts", true)).to(List.of(new StalwartEmailAddress(null, "berk@example.test"),
                    new StalwartEmailAddress(null, "nobody@example.test"))).build();

    private MailTestBench bench;
    private OpenMailboxes mailboxes;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        mailboxes = bench.accessHelper.open();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("Finding the mail of an earlier request")
    class FindEarlier {

        @Test
        @DisplayName("The first request finds none, and looks in Drafts and in Sent")
        void firstRequest_findsNone() {
            // Act and Assert: nothing was sent yet.
            assertThat(bench.sentHelper.findEarlier(mailboxes, new MailFolders(List.of()), EMAIL, "f-sent")).isEmpty();
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().toString()).contains("f-drafts")
                    .contains("f-sent");
        }
    }

    @Nested
    @DisplayName("Finding the addresses that were refused")
    class FindRefused {

        @Test
        @DisplayName("Only those the server turned down for good")
        void refusedAddress_isFound() {
            // Arrange: Berk's copy still waits.
            bench.stalwart.answerMethod("EmailSubmission/get", """
                    {"list":[{"id":"s1","undoStatus":"pending","deliveryStatus":{
                      "berk@example.test":{"delivered":"queued"},"nobody@example.test":{"delivered":"no"}}}]}""");

            // Act and Assert: the other one.
            assertThat(bench.sentHelper.findRefused(mailboxes, "m9")).containsExactly("nobody@example.test");
        }
    }

    @Nested
    @DisplayName("Stopping a mail for everybody")
    class Stop {

        @Test
        @DisplayName("A mail that everybody gets is not touched")
        void nobodyRefused_isNotStopped() {
            // Act and Assert: it goes out.
            assertThat(bench.sentHelper.stop(mailboxes, EMAIL, new StalwartSentEmail("m9", "s1", null), List.of()))
                    .isFalse();
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        @Test
        @DisplayName("A mail whose sending the server forgot cannot be stopped")
        void forgottenSending_isNotStopped() {
            // Act and Assert: Berk has it.
            assertThat(bench.sentHelper.stop(mailboxes, EMAIL, new StalwartSentEmail("m9", null, null),
                    List.of("nobody@example.test"))).isFalse();
        }
    }
}
