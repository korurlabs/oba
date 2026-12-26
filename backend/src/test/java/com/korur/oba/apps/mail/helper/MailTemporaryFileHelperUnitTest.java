package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.MailDriveUpload;
import com.korur.oba.apps.mail.dto.internal.MailFile;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
@DisplayName("The copy of a file of a mail on its way to Drive")
class MailTemporaryFileHelperUnitTest {

    private final LoggingService loggingService = new LoggingService();
    private final MailTemporaryFileHelper helper = new MailTemporaryFileHelper(new MailboxValidator(loggingService),
            loggingService);

    @TempDir
    private Path folder;

    /** A file of zeros that is as long as asked, without holding it. */
    private static final class Zeros extends InputStream {

        private long left;

        private Zeros(long length) {
            left = length;
        }

        @Override
        public int read() {
            left--;
            if (left < 0) {
                return -1;
            }
            return 0;
        }

        @Override
        public int read(byte[] piece, int start, int length) {
            if (left <= 0) {
                return -1;
            }
            int given = (int) Math.min(left, length);
            left -= given;
            return given;
        }
    }

    @Nested
    @DisplayName("Creating it")
    class Create {

        @Test
        @DisplayName("Nobody but Oba can read it")
        void file_isPrivate() throws IOException {
            // Act: create one.
            Path file = helper.create();

            // Assert: empty, and for its owner only.
            assertThat(file).isEmptyFile();
            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file))).isEqualTo("rw-------");
            helper.delete(file);
        }
    }

    @Nested
    @DisplayName("Copying")
    class Copy {

        private Path target() {
            return folder.resolve("copy");
        }

        @Test
        @DisplayName("The copy is whole, has the size that arrived, and the connection is free")
        void file_isWhole() throws IOException {
            // Arrange: the mail says another size.
            InputStream content = spy(new ByteArrayInputStream(new byte[]{1, 2, 3}));

            // Act: copy it.
            MailDriveUpload upload = helper.copy(new MailFile("offer.pdf", 5, content), target());

            // Assert: what the storage has to know.
            assertThat(upload.getSize()).isEqualTo(3);
            assertThat(upload.getOriginalFilename()).isEqualTo("offer.pdf");
            assertThat(Files.readAllBytes(target())).containsExactly(1, 2, 3);
            verify(content).close();
        }

        @Test
        @DisplayName("A file of exactly the limit is copied")
        void fileOfTheLimit_isCopied() throws IOException {
            // Arrange: 25 MiB.
            try (InputStream content = new Zeros(MailboxConstant.FILE_MAX_BYTES)) {

                // Act and Assert: all of it.
                assertThat(helper.copy(new MailFile("a.zip", 1, content), target()).getSize())
                        .isEqualTo(MailboxConstant.FILE_MAX_BYTES);
            }
        }

        @Test
        @DisplayName("A file that is larger than the mail says stops at the limit")
        void fileOverTheLimit_isRefused() throws IOException {
            // Arrange: it would never end.
            try (InputStream content = new Zeros(Long.MAX_VALUE)) {
                MailFile file = new MailFile("a.zip", 1, content);

                // Act and Assert: refused, with no more on the disk than a file may have.
                assertThatThrownBy(() -> helper.copy(file, target())).isInstanceOf(ValidationException.class);
                assertThat(target().toFile().length()).isLessThanOrEqualTo(MailboxConstant.FILE_MAX_BYTES);
            }
        }

        @Test
        @DisplayName("A mail server that breaks off is a failure of the mail server")
        void brokenConnection_isTheMailServers() throws IOException {
            // Arrange: the connection ends in the middle.
            InputStream content = mock(InputStream.class);
            when(content.read(any(byte[].class))).thenReturn(3).thenThrow(new IOException("closed"));

            // Act and Assert: 502, and the connection is given back.
            assertThatThrownBy(() -> helper.copy(new MailFile("a.zip", 9, content), target()))
                    .isInstanceOf(BadGatewayException.class);
            verify(content).close();
        }

        @Test
        @DisplayName("A disk that does not take it is a failure of Oba, and the connection is free")
        void fullDisk_isObas() throws IOException {
            // Arrange: a place that cannot be written.
            InputStream content = spy(new ByteArrayInputStream(new byte[]{1}));

            // Act and Assert: 500.
            assertThatThrownBy(() -> helper.copy(new MailFile("a.zip", 1, content), folder.resolve("none/copy")))
                    .isInstanceOf(InternalServerErrorException.class);
            verify(content).close();
        }
    }

    @Nested
    @DisplayName("Deleting it")
    class Delete {

        @Test
        @DisplayName("It is gone")
        void file_isGone() {
            // Arrange: a copy.
            Path file = helper.create();

            // Act: delete it.
            helper.delete(file);

            // Assert: nothing of it is left.
            assertThat(file).doesNotExist();
        }

        @Test
        @DisplayName("A failure does not reach the user, whose file is saved")
        void failure_isLoggedOnly() throws IOException {
            // Arrange: a folder with something in it cannot be deleted.
            Files.write(folder.resolve("inside"), new byte[]{1});

            // Act and Assert: no exception.
            assertThatCode(() -> helper.delete(folder)).doesNotThrowAnyException();
        }
    }
}
