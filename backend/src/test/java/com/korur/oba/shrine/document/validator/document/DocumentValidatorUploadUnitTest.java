package com.korur.oba.shrine.document.validator.document;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.common.DocumentFileConstant;
import com.korur.oba.shrine.document.repository.document.DocumentRepository;

/**
 * Purpose:
 * Proves the upload checks of the document validator: a missing or empty file is refused, a file of
 * exactly 250 MiB passes and one byte more answers 413, and the file name and title fit 255 characters.
 *
 * Bigger picture:
 * These are the per-file limits of POST /documents/files; the request limit is the multipart filter's.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
class DocumentValidatorUploadUnitTest {

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DocumentValidator validator;

    /**
     * Purpose:
     * Builds a file part that reports the given size without holding that many bytes.
     *
     * Bigger picture:
     * A 250 MiB array would only slow the test down; the check reads the size alone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param size the size the part reports
     * @return the mocked part
     */
    private static MultipartFile fileOfSize(long size) {
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn(size);
        return file;
    }

    /**
     * Purpose:
     * Tests of {@link DocumentValidator#ensureUploadableFile}.
     *
     * Bigger picture:
     * The per-file limit of the upload endpoint.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    class EnsureUploadableFile {

        /**
         * Purpose:
         * Proves that a file of exactly the limit passes.
         *
         * Bigger picture:
         * The limit is inclusive, byte for byte.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A file of exactly 250 MiB passes")
        void fileOfExactlyTheLimit_passes() {
            // Arrange
            MultipartFile file = fileOfSize(DocumentFileConstant.FILE_MAX_BYTES);

            // Act and assert
            assertThatCode(() -> validator.ensureUploadableFile(file)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Proves that one byte above the limit answers 413 with GEN_API_008.
         *
         * Bigger picture:
         * The same answer as the multipart resolver's refusal of a too large file.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("One byte above 250 MiB answers 413 GEN_API_008")
        void fileOneByteAboveTheLimit_isRefusedWith413() {
            // Arrange
            MultipartFile file = fileOfSize(DocumentFileConstant.FILE_MAX_BYTES + 1);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureUploadableFile(file))
                    .isInstanceOfSatisfying(ApplicationException.class, (ApplicationException exception) -> {
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
                        assertThat(exception.getErrorCode()).isEqualTo(ExceptionApiError.FILE_TOO_LARGE.getCode());
                    });
        }

        /**
         * Purpose:
         * Proves that a missing or empty file is refused as a validation error.
         *
         * Bigger picture:
         * The part is optional at binding so access is checked first; this is where it becomes required.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A missing or empty file is refused")
        void missingOrEmptyFile_isRefused() {
            // Arrange
            MockMultipartFile empty = new MockMultipartFile("file", "a.txt", "text/plain", new byte[0]);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureUploadableFile(null)).isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.ensureUploadableFile(empty)).isInstanceOf(ValidationException.class);
        }
    }

    /**
     * Purpose:
     * Tests of {@link DocumentValidator#ensureUploadFileName}.
     *
     * Bigger picture:
     * The name is what the file is downloaded under.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    class EnsureUploadFileName {

        /**
         * Purpose:
         * Proves that a name of 255 characters passes and a blank or longer one is refused.
         *
         * Bigger picture:
         * The file_name column holds 255 characters.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A name of 255 characters passes; a blank or longer one is refused")
        void fileName_mustBeNotBlankAndAtMost255() {
            // Act and assert
            assertThatCode(() -> validator.ensureUploadFileName("a".repeat(255))).doesNotThrowAnyException();
            assertThatThrownBy(() -> validator.ensureUploadFileName("a".repeat(256)))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.ensureUploadFileName(" ")).isInstanceOf(ValidationException.class);
        }
    }

    /**
     * Purpose:
     * Tests of {@link DocumentValidator#ensureUploadTitle}.
     *
     * Bigger picture:
     * The title column holds 255 characters.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    class EnsureUploadTitle {

        /**
         * Purpose:
         * Proves that a title of 255 characters passes and a longer one is refused.
         *
         * Bigger picture:
         * A file's title may be its full name.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A title of 255 characters passes; a longer one is refused")
        void title_mustBeAtMost255() {
            // Act and assert
            assertThatCode(() -> validator.ensureUploadTitle("t".repeat(255))).doesNotThrowAnyException();
            assertThatThrownBy(() -> validator.ensureUploadTitle("t".repeat(256)))
                    .isInstanceOf(ValidationException.class);
        }
    }
}
