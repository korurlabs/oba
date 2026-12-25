package com.korur.oba.apps.mail.validator;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("The checks before a mail is sent")
class MailboxValidatorUnitTest {

    private MailTestBench bench;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("The recipients")
    class EnsureRecipients {

        @Test
        @DisplayName("One bare address is fine")
        void address_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureRecipients(
                    List.of(new StalwartEmailAddress("Berk", "berk@example.test")))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Anything else is refused, so nothing can add a recipient or a header")
        void noAddress_isRefused() {
            // Arrange: none, nothing, a list, a name, and a line break with a second header.
            for (String address : new String[] {null, "", "berk", "berk@example.test, can@other.test",
                    "Berk <berk@example.test>", "berk@example.test\r\nBcc: can@other.test"}) {

                // Act and Assert: refused.
                assertThatThrownBy(() -> bench.validator.ensureRecipients(
                        List.of(new StalwartEmailAddress(null, address)))).isInstanceOf(ValidationException.class);
            }

            // Act and Assert: no recipient at all.
            assertThatThrownBy(() -> bench.validator.ensureRecipients(List.of()))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("The id of a mail to send")
    class EnsureSendId {

        @Test
        @DisplayName("Without one a mail could be sent twice, so it is refused")
        void missingId_isRefused() {
            // Act and Assert: with an id, and without.
            assertThatCode(() -> bench.validator.ensureSendId(UUID.randomUUID())).doesNotThrowAnyException();
            assertThatThrownBy(() -> bench.validator.ensureSendId(null)).isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("The draft a mail goes on with")
    class EnsureOwnDraft {

        private FoundMail find(String mailId, String folderId) {
            bench.stalwart.answerMethod("Email/get",
                    "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"" + folderId + "\":true}}]}");
            return bench.mailLocator.find(bench.accessHelper.open(), mailId);
        }

        @Test
        @DisplayName("Only a draft of the user's own is one; it is replaced, so another mail would be lost")
        void otherMail_isRefused() {
            // Arrange: a draft, a received mail, and a draft of a shared mailbox.
            FoundMail draft = find("own.m1", "f-drafts");
            FoundMail received = find("own.m1", "f-inbox");
            FoundMail sharedDraft = find("info.m1", "f-drafts");

            // Act and Assert: the first only.
            assertThatCode(() -> bench.validator.ensureOwnDraft(draft)).doesNotThrowAnyException();
            assertThatThrownBy(() -> bench.validator.ensureOwnDraft(received)).isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> bench.validator.ensureOwnDraft(sharedDraft))
                    .isInstanceOf(NotFoundException.class);
        }
    }
}
