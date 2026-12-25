package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.io.IOException;

// 4. Internal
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
