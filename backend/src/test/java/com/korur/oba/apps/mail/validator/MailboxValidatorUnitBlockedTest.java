package com.korur.oba.apps.mail.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("What may be done with a mail that is blocked or deleted")
class MailboxValidatorUnitBlockedTest {

    private final MailboxValidator validator = new MailboxValidator(new LoggingService());

    private static FoundMail mailIn(MailboxFolder folder) {
        return new FoundMail(new MailLocation(MailboxKey.OWN, "acc-ayla", "m1"), folder, new MailFolders(List.of()),
                JsonMapper.builder().build().convertValue(Map.of("id", "m1", "keywords", Map.of()),
                        StalwartEmail.class));
    }

    private static void assertRefused(Runnable check, ExceptionDomainMailError error) {
        assertThatThrownBy(check::run).isInstanceOfSatisfying(ValidationException.class,
                refusal -> assertThat(refusal.getErrorCode()).isEqualTo(error.getCode()));
    }

    @Nested
    @DisplayName("Opening its files")
    class EnsureFilesOpen {

        @Test
        @DisplayName("Those of a mail that is not blocked may be opened")
        void harmlessMail_passes() {
            // Act and Assert: nothing to say.
            assertThatCode(() -> validator.ensureFilesOpen(mailIn(MailboxFolder.INBOX))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Those of a blocked mail may not")
        void blockedMail_isRefused() {
            // Act and Assert: with a code of its own.
            assertRefused(() -> validator.ensureFilesOpen(mailIn(MailboxFolder.BLOCKED)),
                    ExceptionDomainMailError.VAL_FILES_BLOCKED);
        }
    }

    @Nested
    @DisplayName("Deleting it")
    class EnsureNotDeleted {

        @ParameterizedTest(name = "in {0}")
        @EnumSource(value = MailboxFolder.class, names = "TRASH", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A mail in any other folder can be deleted")
        void mailElsewhere_passes(MailboxFolder folder) {
            // Act and Assert: nothing to say.
            assertThatCode(() -> validator.ensureNotDeleted(mailIn(folder))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One in the bin is not deleted again")
        void deletedMail_isRefused() {
            // Act and Assert: with a code of its own.
            assertRefused(() -> validator.ensureNotDeleted(mailIn(MailboxFolder.TRASH)),
                    ExceptionDomainMailError.VAL_ALREADY_DELETED);
        }
    }
}
