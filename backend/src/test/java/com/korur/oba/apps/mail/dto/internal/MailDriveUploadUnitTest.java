package com.korur.oba.apps.mail.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

// 4. Internal
import com.korur.oba.apps.mail.service.MailboxQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("A file of a mail on its way to Drive")
class MailDriveUploadUnitTest {

    private static final byte[] CONTENT = {1, 2, 3};

    private final MailboxQueryService mailbox = mock(MailboxQueryService.class);
    private final InputStream opened = spy(new ByteArrayInputStream(CONTENT));

    private MailDriveUpload upload(long size) {
        return new MailDriveUpload(mailbox, "own.m1", "b1", "offer.pdf", size);
    }

    private MailDriveUpload openedUpload() {
        when(mailbox.openAttachment("own.m1", "b1")).thenReturn(new MailFile("offer.pdf", 3, opened));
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
            // Act and Assert: by the size the mail server named.
            assertThat(upload(size).isEmpty()).isEqualTo(isEmpty);
            assertThat(upload(size).getSize()).isEqualTo(size);
        }

        @Test
        @DisplayName("Asking for it fetches nothing")
        void description_fetchesNothing() {
            // Act: what Drive checks before it takes the file.
            upload(3).getSize();

            // Assert: a file that Drive refuses is never fetched.
            verifyNoInteractions(mailbox);
        }
    }

    @Nested
    @DisplayName("Its bytes")
    class Content {

        @Test
        @DisplayName("They come from the mail server as they are read")
        void stream_isThatOfTheMailServer() {
            // Act and Assert: the very stream, not a copy.
            assertThat(openedUpload().getInputStream()).isSameAs(opened);
        }

        @Test
        @DisplayName("Read at once, they end the connection to the mail server")
        void bytes_closeTheStream() throws IOException {
            // Act: read all.
            byte[] bytes = openedUpload().getBytes();

            // Assert: complete, and the connection is free.
            assertThat(bytes).containsExactly(CONTENT);
            verify(opened).close();
        }

        @Test
        @DisplayName("Written to a file, they end the connection to the mail server")
        void transfer_closesTheStream(@TempDir Path folder) throws IOException {
            // Act: write them.
            Path file = folder.resolve("offer.pdf");
            openedUpload().transferTo(file.toFile());

            // Assert: complete, and the connection is free.
            assertThat(Files.readAllBytes(file)).containsExactly(CONTENT);
            verify(opened).close();
        }
    }
}
