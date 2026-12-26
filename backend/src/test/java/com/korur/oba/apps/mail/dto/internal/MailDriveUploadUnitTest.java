package com.korur.oba.apps.mail.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("A file of a mail on its way to Drive")
class MailDriveUploadUnitTest {

    private static final byte[] CONTENT = {1, 2, 3};

    @TempDir
    private Path folder;

    private MailDriveUpload upload(long size) {
        return new MailDriveUpload(folder.resolve("copy"), "offer.pdf", size);
    }

    private MailDriveUpload copiedUpload() throws IOException {
        Files.write(folder.resolve("copy"), CONTENT);
        return upload(3);
    }

    @Nested
    @DisplayName("What it is")
    class Description {

        @Test
        @DisplayName("Its name is that of the attachment")
        void name_isThatOfTheAttachment() {
            // Act and Assert: under both names Drive can ask for.
            assertThat(upload(3).getName()).isEqualTo("offer.pdf");
            assertThat(upload(3).getOriginalFilename()).isEqualTo("offer.pdf");
        }

        @Test
        @DisplayName("Its type says nothing, because the sender chose the one in the mail")
        void type_isNotTrusted() {
            // Act and Assert: Drive goes by the name.
            assertThat(upload(3).getContentType()).isEqualTo("application/octet-stream");
        }

        @ParameterizedTest(name = "{0} bytes: {1}")
        @CsvSource({"0,true", "1,false"})
        @DisplayName("It is empty without a byte")
        void size_decidesWhetherItIsEmpty(long size, boolean isEmpty) {
            // Act and Assert: by its size.
            assertThat(upload(size).isEmpty()).isEqualTo(isEmpty);
            assertThat(upload(size).getSize()).isEqualTo(size);
        }
    }

    @Nested
    @DisplayName("Its bytes")
    class Content {

        @Test
        @DisplayName("A second try of the storage reads them from the beginning")
        void stream_startsAnew() throws IOException {
            // Arrange: a copy.
            MailDriveUpload upload = copiedUpload();

            // Act and Assert: whole each time.
            try (InputStream first = upload.getInputStream(); InputStream second = upload.getInputStream()) {
                assertThat(first.readAllBytes()).containsExactly(CONTENT);
                assertThat(second.readAllBytes()).containsExactly(CONTENT);
            }
        }

        @Test
        @DisplayName("They can be read at once")
        void bytes_areWhole() throws IOException {
            // Act and Assert: complete.
            assertThat(copiedUpload().getBytes()).containsExactly(CONTENT);
        }

        @Test
        @DisplayName("Written to a file, they replace what it had")
        void transfer_replacesTheTarget() throws IOException {
            // Arrange: a file that is there already.
            Path target = Files.write(folder.resolve("offer.pdf"), new byte[]{9, 9, 9, 9});

            // Act: write them.
            copiedUpload().transferTo(target.toFile());

            // Assert: complete, and nothing of before.
            assertThat(Files.readAllBytes(target)).containsExactly(CONTENT);
        }
    }
}
