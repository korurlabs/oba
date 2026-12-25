package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The names of files in a mail")
class MailFileNameUtilUnitTest {

    @Nested
    @DisplayName("Cleaning a name")
    class Clean {

        @Test
        @DisplayName("A plain name stays as the sender wrote it")
        void plainName_stays() {
            // Act and Assert: letters of every language and spaces are fine.
            assertThat(MailFileNameUtil.clean("Teklif \u015eubat 2026.pdf")).isEqualTo("Teklif \u015eubat 2026.pdf");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"../../etc/passwd,passwd", "C:\\Users\\ayla\\run.bat,run.bat"})
        @DisplayName("Folders in front of the name go")
        void path_isRemoved(String name, String cleaned) {
            // Act and Assert: neither kind of slash can lead out of the reader's download folder.
            assertThat(MailFileNameUtil.clean(name)).isEqualTo(cleaned);
        }

        @ParameterizedTest(name = "{1}")
        @CsvSource({"invoice\u202efdp.exe,invoicefdp.exe", "'a\r\nb.pdf',ab.pdf"})
        @DisplayName("Characters nobody sees go, or a program could look like a document")
        void hiddenCharacters_areRemoved(String name, String cleaned) {
            // Act and Assert: a turned reading direction and a line break.
            assertThat(MailFileNameUtil.clean(name)).isEqualTo(cleaned);
        }

        @ParameterizedTest(name = "<{0}>")
        @NullSource
        @ValueSource(strings = {"  ", "folder/", "\u202e"})
        @DisplayName("A file without a usable name gets a plain one")
        void noName_getsAPlainOne(String name) {
            // Act and Assert: something to save it under.
            assertThat(MailFileNameUtil.clean(name)).isEqualTo("attachment");
        }

        @Test
        @DisplayName("A very long name is cut before its extension, so the file still opens")
        void longName_keepsItsExtension() {
            // Act and Assert: no longer than a file system takes, and still a PDF.
            assertThat(MailFileNameUtil.clean("a".repeat(500) + ".pdf")).isEqualTo("a".repeat(196) + ".pdf");
        }

        @ParameterizedTest(name = "a dot and {0} characters")
        @ValueSource(ints = {0, 300})
        @DisplayName("A very long name without an extension is cut at its end")
        void longNameWithoutExtension_isCut(int charactersAfterDot) {
            // Act: nothing after the dot, or too much for an extension.
            String cleaned = MailFileNameUtil.clean("a".repeat(500) + "." + "b".repeat(charactersAfterDot));

            // Assert: no longer than a file system takes.
            assertThat(cleaned).hasSize(200).startsWith("a".repeat(199));
        }
    }

    @Nested
    @DisplayName("Cleaning a type")
    class CleanType {

        @Test
        @DisplayName("A type that looks like one stays")
        void type_stays() {
            // Act and Assert: as the sender gave it.
            assertThat(MailFileNameUtil.cleanType("application/vnd.ms-excel")).isEqualTo("application/vnd.ms-excel");
        }

        @ParameterizedTest(name = "<{0}>")
        @NullSource
        @ValueSource(strings = {"", "pdf", "text/html; charset=x", "text/html\r\nX-Other: 1"})
        @DisplayName("Anything else is the type of an unknown file, so it carries nothing into a header")
        void strangeType_isUnknown(String type) {
            // Act and Assert: nothing of it is passed on.
            assertThat(MailFileNameUtil.cleanType(type)).isEqualTo("application/octet-stream");
        }
    }
}
