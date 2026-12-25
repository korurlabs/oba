package com.korur.oba.apps.mail.validator;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

@DisplayName("The checks of the Mail app")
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

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "berk", "berk@example.test, can@other.test", "Berk <berk@example.test>",
                "berk@example.test\r\nBcc: can@other.test"})
        @DisplayName("Anything else is refused, so nothing can add a recipient or a header")
        void noAddress_isRefused(String address) {
            // Arrange: a mail to it.
            List<StalwartEmailAddress> recipients = List.of(new StalwartEmailAddress(null, address));

            // Act and Assert: it is not sent.
            assertThatThrownBy(() -> bench.validator.ensureRecipients(recipients))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("A mail to nobody is refused")
        void nobody_isRefused() {
            // Act and Assert: no recipient at all.
            assertThatThrownBy(() -> bench.validator.ensureRecipients(List.of()))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("The id of a mail to send")
    class EnsureSendId {

        @Test
        @DisplayName("A mail with an id is fine")
        void id_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureSendId(UUID.randomUUID())).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Without one a mail could be sent twice, so it is refused")
        void missingId_isRefused() {
            // Act and Assert: it is not sent.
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
        @DisplayName("A draft of the user's own is one")
        void ownDraft_passes() {
            // Arrange: a draft of Ayla's.
            FoundMail draft = find("own.m1", "f-drafts");

            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureOwnDraft(draft)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0} in {1}")
        @CsvSource({"own.m1,f-inbox", "info.m1,f-drafts"})
        @DisplayName("A received mail and a draft of a shared mailbox are none; a draft is replaced, so they would be lost")
        void otherMail_isRefused(String mailId, String folderId) {
            // Arrange: another mail.
            FoundMail mail = find(mailId, folderId);

            // Act and Assert: it is not touched.
            assertThatThrownBy(() -> bench.validator.ensureOwnDraft(mail)).isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("What the mail server says of a mail to send")
    class EnsureTaken {

        private final List<StalwartEmailAddress> recipients = List.of(
                new StalwartEmailAddress(null, "berk@example.test"), new StalwartEmailAddress(null, "Selin@Out.test"));

        @Test
        @DisplayName("Without a refusal the mail was taken")
        void noRefusal_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureTaken(new StalwartSentEmail("m9", "s1", null), recipients))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Only the addresses outside the organization are named")
        void outsideAddress_isNamed() {
            // Arrange: the words of the server.
            StalwartSentEmail sent = new StalwartSentEmail("m9", null,
                    "this server only delivers mail to its own domains, and out.test is not one of them.");

            // Act: check it.
            ValidationException refusal = catchThrowableOfType(ValidationException.class,
                    () -> bench.validator.ensureTaken(sent, recipients));

            // Assert: Selin, not Berk.
            assertThat(refusal).hasMessage(ExceptionDomainMailError.VAL_RECIPIENT_OUTSIDE.getMessage());
            assertThat(refusal.getErrorValues()).isEqualTo(Map.of("recipients", List.of("Selin@Out.test")));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "Too many mails today."})
        @DisplayName("Any other reason says that the mail was not sent, without the words of the server")
        void otherReason_isNotSent(String reason) {
            // Arrange: a refusal of another kind.
            StalwartSentEmail sent = new StalwartSentEmail("m9", null, reason);

            // Act and Assert: not sent.
            assertThatThrownBy(() -> bench.validator.ensureTaken(sent, recipients))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_MAIL_NOT_SENT.getMessage());
        }
    }
}
