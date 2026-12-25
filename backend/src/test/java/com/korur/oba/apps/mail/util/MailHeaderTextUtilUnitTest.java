package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Foreign text in a header")
class MailHeaderTextUtilUnitTest {

    @Nested
    @DisplayName("Cleaning it")
    class Clean {

        @ParameterizedTest
        @ValueSource(strings = {"Offer\r\nBcc: x", "Offer\nBcc: x", "Offer\u2028Bcc: x", "Offer\u0085\tBcc: x",
                "\u0000Offer\u0000Bcc: x\n"})
        @DisplayName("Line breaks and other control characters become one space")
        void controlCharacters_becomeOneSpace(String text) {
            // Act and Assert: one line.
            assertThat(MailHeaderTextUtil.clean(text, 100)).isEqualTo("Offer Bcc: x");
        }

        @ParameterizedTest
        @ValueSource(strings = {"Teklif: çay, 5 €", "abc", ""})
        @DisplayName("Other text stays as it is")
        void plainText_stays(String text) {
            // Act and Assert: nothing changed.
            assertThat(MailHeaderTextUtil.clean(text, 100)).isEqualTo(text);
        }

        @Test
        @DisplayName("Too long a text is cut")
        void longText_isCut() {
            // Act and Assert: the beginning of it.
            assertThat(MailHeaderTextUtil.clean("abcdef", 3)).isEqualTo("abc");
        }

        @Test
        @DisplayName("A letter of two characters is never cut in half")
        void emojiAtTheEnd_isLeftOut() {
            // Act and Assert: the smiley does not fit any more.
            assertThat(MailHeaderTextUtil.clean("ab\uD83D\uDE00", 3)).isEqualTo("ab");
        }

        @Test
        @DisplayName("No text stays no text")
        void missingText_staysMissing() {
            // Act and Assert: a mail needs neither a subject nor a name.
            assertThat(MailHeaderTextUtil.clean(null, 3)).isNull();
        }
    }
}
