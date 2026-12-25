package com.korur.oba.apps.mail.validator;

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
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartMailbox;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    @DisplayName("Calling a mail back")
    class EnsureCanceled {

        @Test
        @DisplayName("One that was stopped in time can be put back")
        void stoppedMail_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureCanceled(true, "s1")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One that has left cannot")
        void leftMail_isRefused() {
            // Act and Assert: too late.
            assertThatThrownBy(() -> bench.validator.ensureCanceled(false, "s1"))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
        }
    }

    @Nested
    @DisplayName("Moving a mail")
    class EnsureMoveTarget {

        @ParameterizedTest
        @EnumSource(value = MailboxFolder.class, names = {"DRAFTS", "SENT"})
        @DisplayName("Not to Drafts or Sent, where it would look like one the user wrote")
        void writtenFolder_isRefused(MailboxFolder folder) {
            // Act and Assert: it stays where it is.
            assertThatThrownBy(() -> bench.validator.ensureMoveTarget(folder))
                    .isInstanceOf(ValidationException.class);
        }

        @ParameterizedTest
        @EnumSource(value = MailboxFolder.class, names = {"DRAFTS", "SENT"}, mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("To every other folder")
        void otherFolder_passes(MailboxFolder folder) {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureMoveTarget(folder)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("A mail that was changed")
    class EnsureChanged {

        private final MailLocation location = new MailLocation(MailboxKey.OWN, "acc", "m1");

        @Test
        @DisplayName("One the server changed is fine")
        void changedMail_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureChanged(true, location)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One that is gone is not found")
        void goneMail_isRefused() {
            // Act and Assert: it was destroyed in between.
            assertThatThrownBy(() -> bench.validator.ensureChanged(false, location))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_MAIL_FOUND.getMessage());
        }
    }

    @Nested
    @DisplayName("The folder a mail goes to")
    class EnsureFolder {

        @Test
        @DisplayName("One the server has is fine")
        void folder_passes() {
            // Arrange: an archive.
            StalwartMailbox archive = new StalwartMailbox("f1", "archive", 0, 0);

            // Act and Assert: it is handed on.
            assertThat(bench.validator.ensureFolder(Optional.of(archive), "archive")).isEqualTo(archive);
        }

        @Test
        @DisplayName("Without one the mail has no place to go")
        void missingFolder_isRefused() {
            // Act and Assert: the caller may try again later.
            assertThatThrownBy(() -> bench.validator.ensureFolder(Optional.empty(), "archive"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("A mail that was put back")
    class EnsureRestored {

        private final MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), "f-trash", Map.of());

        @Test
        @DisplayName("One the server took back is fine")
        void restoredMail_passes() {
            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureRestored(true, restore)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One whose folder is gone cannot be put back")
        void refusedMail_isTooLate() {
            // Act and Assert: too late.
            assertThatThrownBy(() -> bench.validator.ensureRestored(false, restore))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainMailError.NOT_CHANGE_FOUND.getMessage());
        }
    }

    @Nested
    @DisplayName("A mail that is to be put back")
    class EnsureStillThere {

        private Optional<StalwartEmail> mailIn(String folderId) {
            return Optional.of(JsonMapper.builder().build().readValue(
                    "{\"id\":\"m1\",\"mailboxIds\":{\"" + folderId + "\":true}}", StalwartEmail.class));
        }

        @ParameterizedTest(name = "moved to {0}, now in {1}")
        @CsvSource(value = {"f-trash,f-trash", "f-trash,f-inbox", "null,f-other"}, nullValues = "null")
        @DisplayName("One where the change left it, one that is back already, and one that was not moved")
        void mailInPlace_passes(String movedTo, String folderId) {
            // Arrange: it was in the inbox.
            MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), movedTo, Map.of());

            // Act and Assert: nothing is thrown.
            assertThatCode(() -> bench.validator.ensureStillThere(mailIn(folderId), restore))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One that was moved on since stays there")
        void movedMail_isTooLate() {
            // Arrange: it went to the trash, and from there to another folder.
            MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), "f-trash", Map.of());

            // Act and Assert: too late.
            assertThatThrownBy(() -> bench.validator.ensureStillThere(mailIn("f-other"), restore))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("One that is gone cannot be put back")
        void goneMail_isTooLate() {
            // Arrange: only its keywords changed.
            MailRestore restore = new MailRestore("own.m1", List.of("f-inbox"), null, Map.of());

            // Act and Assert: too late.
            assertThatThrownBy(() -> bench.validator.ensureStillThere(Optional.empty(), restore))
                    .isInstanceOf(NotFoundException.class);
        }
    }
}
