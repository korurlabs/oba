package com.korur.oba.apps.mail.helper;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The names of files in a mail")
class MailFileNameHelperUnitTest {

    @Nested
    @DisplayName("Cleaning a name")
    class Clean {

        @Test
        @DisplayName("A plain name stays as the sender wrote it")
        void plainName_stays() {
            // Act and Assert: letters of every language and spaces are fine.
            assertThat(MailFileNameHelper.clean("Teklif \u015eubat 2026.pdf")).isEqualTo("Teklif \u015eubat 2026.pdf");
        }

        @Test
        @DisplayName("Folders in front of the name go")
        void path_isRemoved() {
            // Act and Assert: neither kind of slash can lead out of the reader's download folder.
            assertThat(MailFileNameHelper.clean("../../etc/passwd")).isEqualTo("passwd");
            assertThat(MailFileNameHelper.clean("C:\\Users\\ayla\\run.bat")).isEqualTo("run.bat");
        }

        @Test
        @DisplayName("Characters nobody sees go, or a program could look like a document")
        void hiddenCharacters_areRemoved() {
            // Act and Assert: a turned reading direction and a line break.
            assertThat(MailFileNameHelper.clean("invoice\u202efdp.exe")).isEqualTo("invoicefdp.exe");
            assertThat(MailFileNameHelper.clean("a\r\nb.pdf")).isEqualTo("ab.pdf");
        }

        @Test
        @DisplayName("A file without a usable name gets a plain one")
        void noName_getsAPlainOne() {
            // Act and Assert: no name, an empty one, and a folder only.
            assertThat(MailFileNameHelper.clean(null)).isEqualTo("attachment");
            assertThat(MailFileNameHelper.clean("  ")).isEqualTo("attachment");
            assertThat(MailFileNameHelper.clean("folder/")).isEqualTo("attachment");
        }

        @Test
        @DisplayName("A very long name is cut")
        void longName_isCut() {
            // Act and Assert: no longer than a file system takes.
            assertThat(MailFileNameHelper.clean("a".repeat(500))).hasSize(200);
        }
    }
}
