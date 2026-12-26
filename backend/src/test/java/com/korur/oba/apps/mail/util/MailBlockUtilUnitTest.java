package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Which mails are kept from the user")
class MailBlockUtilUnitTest {

    private static StalwartEmail mail(String keyword) {
        return read(Map.of("id", "m1", "keywords", Map.of(keyword, true)));
    }

    private static StalwartEmail read(Map<String, Object> mail) {
        return JsonMapper.builder().build().convertValue(mail, StalwartEmail.class);
    }

    @Nested
    @DisplayName("Whether a mail is blocked")
    class IsBlocked {

        @ParameterizedTest(name = "in {0}")
        @EnumSource(value = MailboxFolder.class, names = {"BLOCKED", "TRASH"}, mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("In every other folder it is not, whatever its marks say")
        void otherFolder_isNotBlocked(MailboxFolder folder) {
            // Act and Assert: the user moved it out of Blocked.
            assertThat(MailBlockUtil.isBlocked(folder, mail("oba-blocked"))).isFalse();
        }

        @Test
        @DisplayName("In Blocked it is, also without a mark")
        void blockedFolder_isBlocked() {
            // Act and Assert: the folder says it.
            assertThat(MailBlockUtil.isBlocked(MailboxFolder.BLOCKED, mail("$seen"))).isTrue();
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"oba-blocked,true", "$seen,false"})
        @DisplayName("In the bin the mark decides")
        void deletedMail_dependsOnItsMark(String keyword, boolean isBlocked) {
            // Act and Assert: deleting it does not make it harmless.
            assertThat(MailBlockUtil.isBlocked(MailboxFolder.TRASH, mail(keyword))).isEqualTo(isBlocked);
        }

        @Test
        @DisplayName("In the bin it is when its marks are not known")
        void unknownMarks_countAsBlocked() {
            // Act and Assert: opening it could do harm.
            assertThat(MailBlockUtil.isBlocked(MailboxFolder.TRASH, read(Map.of("id", "m1")))).isTrue();
        }
    }
}
