package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.SentMail;
import com.korur.oba.apps.mail.dto.response.MailboxAttachmentResponse;
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDraftResponse;
import com.korur.oba.apps.mail.dto.response.MailboxSentResponse;
import com.korur.oba.apps.mail.enums.MailSendOutcome;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Building the answers about a mailbox")
class MailboxMapperUnitTest {

    private final MailboxMapper mapper = new MailboxMapper();

    @Nested
    @DisplayName("The numbers beside the menu")
    class ToCountsResponse {

        @Test
        @DisplayName("The inbox counts unread mail and the others all mail")
        void everyFolder_isCounted() {
            // Arrange: folders whose numbers all differ.
            List<StalwartMailbox> folders = List.of(new StalwartMailbox("1", "inbox", 90, 4),
                    new StalwartMailbox("2", "snoozed", 5, 50), new StalwartMailbox("3", "drafts", 2, 20),
                    new StalwartMailbox("4", "junk", 3, 30), new StalwartMailbox("5", "trash", 70, 7));

            // Act: map them.
            MailboxCountsResponse counts = mapper.toCountsResponse(folders);

            // Assert: each number is that of its own folder.
            assertThat(counts.inbox()).isEqualTo(4);
            assertThat(counts.later()).isEqualTo(5);
            assertThat(counts.drafts()).isEqualTo(2);
            assertThat(counts.blocked()).isEqualTo(3);
        }

        @Test
        @DisplayName("A folder the mailbox does not have yet counts nothing")
        void missingFolder_countsNothing() {
            // Act: map a mailbox without folders.
            MailboxCountsResponse counts = mapper.toCountsResponse(List.of());

            // Assert: zero everywhere.
            assertThat(counts).isEqualTo(new MailboxCountsResponse(0, 0, 0, 0));
        }
    }

    @Nested
    @DisplayName("The answer to a change")
    class ToChangeResponse {

        @Test
        @DisplayName("It holds the token that undoes the change")
        void token_isPassedOn() {
            // Act and Assert: the only field.
            assertThat(mapper.toChangeResponse("token").undoToken()).isEqualTo("token");
        }
    }

    @Nested
    @DisplayName("The answer to saving a draft")
    class ToDraftResponse {

        @Test
        @DisplayName("It holds the draft's id and the token that undoes the save")
        void draft_isMapped() {
            // Act and Assert: every field.
            assertThat(mapper.toDraftResponse("own.m9", "token"))
                    .isEqualTo(new MailboxDraftResponse("own.m9", "token"));
        }
    }

    @Nested
    @DisplayName("The answer to sending a mail")
    class ToSentResponse {

        @Test
        @DisplayName("It holds the outcome, the token that calls the mail back and who did not get it")
        void sentMail_isMapped() {
            // Arrange: a mail one of its recipients did not get.
            SentMail sent = new SentMail("m9", "s1", false, MailSendOutcome.SENT,
                    List.of("nobody@example.test"));

            // Act and Assert: every field.
            assertThat(mapper.toSentResponse(sent, "token"))
                    .isEqualTo(new MailboxSentResponse("token", MailSendOutcome.SENT,
                            List.of("nobody@example.test")));
        }
    }

    @Nested
    @DisplayName("An uploaded file")
    class ToAttachmentResponse {

        @Test
        @DisplayName("It is an attachment under a name without folders")
        void file_isMapped() {
            // Act and Assert: every field.
            assertThat(mapper.toAttachmentResponse("b1", "../offer.pdf", "application/pdf", 12))
                    .isEqualTo(new MailboxAttachmentResponse("b1", "offer.pdf", "application/pdf", 12));
        }
    }
}
