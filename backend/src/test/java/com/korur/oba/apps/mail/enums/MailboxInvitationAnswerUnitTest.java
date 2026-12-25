package com.korur.oba.apps.mail.enums;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("How an invitation is answered")
class MailboxInvitationAnswerUnitTest {

    @Nested
    @DisplayName("The mark the mail gets")
    class GetKeyword {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"ACCEPTED,oba-accepted", "DECLINED,oba-declined"})
        @DisplayName("It belongs to the answer")
        void answer_hasItsMark(MailboxInvitationAnswer answer, String keyword) {
            // Act and Assert: the list shows by it how the mail was answered.
            assertThat(answer.getKeyword()).isEqualTo(keyword);
        }
    }
}
