package com.korur.oba.apps.mail.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("A mail that was found")
class FoundMailUnitTest {

    private static FoundMail mailIn(MailboxFolder folder) {
        return new FoundMail(new MailLocation(MailboxKey.OWN, "acc-ayla", "m1"), folder, new MailFolders(List.of()),
                JsonMapper.builder().build().convertValue(Map.of("id", "m1", "subject", "Salary", "keywords",
                        Map.of()), StalwartEmail.class));
    }

    @Nested
    @DisplayName("Whether it is blocked")
    class IsBlocked {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"BLOCKED,true", "INBOX,false", "TRASH,false"})
        @DisplayName("Its folder and its marks say so")
        void folder_decides(MailboxFolder folder, boolean isBlocked) {
            // Act and Assert: a mail without marks.
            assertThat(mailIn(folder).isBlocked()).isEqualTo(isBlocked);
        }
    }

    @Nested
    @DisplayName("Its name in a log")
    class ToString {

        @Test
        @DisplayName("It is its id, and nothing it says")
        void name_isItsId() {
            // Act and Assert: whoever reads the logs reads no mail.
            assertThat(mailIn(MailboxFolder.INBOX)).hasToString("own.m1");
        }
    }
}
